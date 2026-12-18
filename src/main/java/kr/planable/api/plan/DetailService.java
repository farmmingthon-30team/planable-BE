package kr.planable.api.plan;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.RegionEntity;
import kr.planable.api.meta.RegionRepository;
import kr.planable.api.meta.ServicePriceEntity;
import kr.planable.api.plan.DetailDtos.DetailItem;
import kr.planable.api.plan.DetailDtos.DetailRequest;
import kr.planable.api.plan.DetailDtos.DetailResponse;
import kr.planable.api.plan.DetailDtos.LocalSupport;
import kr.planable.api.plan.DetailDtos.ResourceCard;
import kr.planable.api.plan.DetailDtos.Source;
import kr.planable.api.plan.PlanAdapter.Candidate;
import kr.planable.api.plan.PlanAdapter.Prepared;
import kr.planable.api.plan.PlanAdapter.ProgramRow;
import kr.planable.api.plan.PlanDtos.NeedIn;
import kr.planable.api.plan.PlanDtos.OptionItem;
import kr.planable.api.plan.PlanDtos.OptionOut;
import kr.planable.api.plan.PlanDtos.OtherProgram;
import kr.planable.api.plan.PlanDtos.Why;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 피그마 「이 안의 자세한 내용」. /plans/options 와 같은 계산으로 그 option_kind 안을 다시 찾고,
 * 품목마다 어디서 받을 수 있는지(자원 카드)와 먼저 알아볼 제도를 붙인다. 아무것도 저장하지 않는다.
 */
@Service
public class DetailService {

    static final String DEFAULT_KIND = "balanced";
    /** details_json 중 화면에 낼 필요가 없는 내부 키(코드·대응표 이름). 나머지는 있는 그대로 낸다. */
    static final Set<String> INTERNAL_DETAIL_KEYS = Set.of("kind_code", "facility_code", "center_id", "item_map");
    static final Map<String, String> PRICE_TEXT = Map.of(
            "estimated", "가정 금액", "inquire", "가격 문의", "unknown", "확인 필요");
    private static final Pattern HOURS_UNIT = Pattern.compile("(\\d+)시간");
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };
    /** 지구 반지름(km). 가운데 점 사이 직선거리(대권거리) 계산용 물리 상수. */
    private static final double EARTH_RADIUS_KM = 6371.0;

    public record Result(DetailResponse data, List<kr.planable.api.common.ApiWarning> warnings) {
    }

    public record Selection(Result detail, OptionOut option) {
    }

    private final PlanService plans;
    private final PlanAdapter adapter;
    private final RegionRepository regionRepository;
    private final NamedParameterJdbcTemplate jdbc;
    private final JsonMapper jsonMapper;
    private final int perItem;

    public DetailService(PlanService plans, PlanAdapter adapter, RegionRepository regionRepository,
                         NamedParameterJdbcTemplate jdbc, JsonMapper jsonMapper,
                         @Value("${app.detail.resources-per-item}") int perItem) {
        this.plans = plans;
        this.adapter = adapter;
        this.regionRepository = regionRepository;
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
        this.perItem = perItem;
    }

    public Result detail(DetailRequest req) {
        return select(req).detail();
    }

    public Selection select(DetailRequest req) {
        String kind = req.optionKind() == null || req.optionKind().isBlank() ? DEFAULT_KIND : req.optionKind().strip();
        if (!PlanService.KIND_BY_ENGINE_LABEL.containsValue(kind)) {
            throw new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), "option_kind");
        }
        PlanService.Computed computed = plans.compute(req.input()); // /plans/options 와 같은 계산
        Prepared p = computed.prepared();
        OptionOut option = computed.result().data().options().stream()
                .filter(o -> o.kind().equals(kind)).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "이 조건에서는 그 안이 나오지 않아요", "option_kind"));

        RegionEntity home = regionRepository.findById(p.regionCode()).orElseThrow();
        Set<String> keys = new LinkedHashSet<>();
        option.items().forEach(i -> keys.add(i.service()));

        List<DetailItem> items = new ArrayList<>();
        Set<String> serviceCodes = new LinkedHashSet<>();
        for (OptionItem it : option.items()) {
            if (it.service().startsWith(PlanAdapter.PROGRAM_KEY_PREFIX)) {
                continue; // 다른 제도로 해결하는 항목은 other_programs_first 에 있다
            }
            Candidate c = p.candidate(it.service());
            serviceCodes.add(it.service());
            items.add(item(p, option, keys, it, c, home));
        }

        List<OtherProgram> first = new ArrayList<>();
        List<LocalSupport> local = new ArrayList<>();
        if (!serviceCodes.isEmpty()) {
            for (ProgramRow r : adapter.programs(serviceCodes, p.regionCode(), p.age(), p.disabilityTypes(), Set.of("first", "check"))) {
                if ("first".equals(r.relation())) {
                    first.add(new OtherProgram(r.name(), r.level(), r.target(), r.howToApply(), r.why(), r.matchMethod(), r.source()));
                } else if (!"central".equals(r.level())) {
                    local.add(new LocalSupport(r.serviceCode(), r.name(), r.level(), r.target(), r.howToApply(), r.why(),
                            r.matchMethod(), r.relation(), r.source()));
                }
            }
        }

        // 금액은 /plans/options 의 같은 안 값을 그대로 쓴다(BudgetCalculator 로 이미 계산된 값). 새로 더하지 않는다.
        var data = new DetailResponse(kind, option.ratio(), option.budgetKrw(), option.monthlyCostKrw(),
                option.oneTimeCostKrw(), option.remainingKrw(), items, first, local);
        return new Selection(new Result(data, computed.result().warnings()), option);
    }

    // ---- 품목 ----

    private DetailItem item(Prepared p, OptionOut option, Set<String> keys, OptionItem it, Candidate c, RegionEntity home) {
        boolean oneTime = c != null && c.oneTime();
        long monthly = oneTime ? 0 : it.monthlyKrw();
        long once = oneTime ? it.monthlyKrw() : 0;
        ServicePriceEntity price = c == null ? null : c.price();

        // why: /plans/options 의 같은 안에서 이 품목이 채운 욕구 항목(need_covered)만 그대로 가져온다.
        Set<String> needIds = new LinkedHashSet<>();
        for (NeedIn n : p.needs()) {
            if (it.service().equals(PlanService.matchingService(p, n, keys))) {
                needIds.add(n.id());
            }
        }
        List<Why> why = option.why().stream()
                .filter(w -> "need_covered".equals(w.code()) && needIds.contains(w.needId())).toList();

        List<ResourceCard> all = resources(it.service(), home, p.age());
        List<ResourceCard> shown = all.subList(0, Math.min(perItem, all.size()));
        return new DetailItem(it.service(), it.label(), monthly, once, frequency(c), price == null ? null : price.getAmountKrw(),
                it.priceStatus(), assumption(c), why, all.isEmpty(), List.copyOf(shown), all.size() - shown.size());
    }

    static String frequency(Candidate c) {
        if (c == null) {
            return null;
        }
        if (c.oneTime()) {
            return "한 번";
        }
        String unit = c.price() == null ? null : c.price().getUnit();
        if (unit == null) {
            return null;
        }
        if ("월".equals(unit)) {
            return "매달";
        }
        Matcher m = HOURS_UNIT.matcher(unit);
        if (m.matches()) {
            return "월 " + (c.units() * Integer.parseInt(m.group(1))) + "시간";
        }
        return "월 " + c.units() + unit;
    }

    /** 왜 그 금액인지. 단가 근거(service_prices.basis_note)와 수량을 센 방법을 적는다. 가정이면 가정이라고 쓴다. */
    static String assumption(Candidate c) {
        if (c == null) {
            return null;
        }
        ServicePriceEntity price = c.price();
        List<String> parts = new ArrayList<>();
        if (price == null || price.getAmountKrw() == null) {
            parts.add("단가 자료가 없어 금액을 셀 수 없어요");
        } else {
            switch (price.getPriceStatus()) {
                case "estimated" -> parts.add("가정 금액이에요");
                case "inquire" -> parts.add("가격은 문의해야 해요");
                case "unknown" -> parts.add("금액을 확인해야 해요");
                default -> { }
            }
            String unit = price.getUnit();
            if (c.oneTime()) {
                // services.kind='purchase' 는 한 번 사는 물품으로 센다. 단가표 단위가 '월'이어도 첫 달에 한 번만 든다.
                parts.add(String.format("한 번 사는 물품이라 첫 달에만 %,d원이 든다고 계산했어요", price.getAmountKrw()));
            } else {
                String per = "월".equals(unit) ? "한 달에" : (unit.matches("\\d.*") ? unit + "에" : "1" + unit + "에");
                parts.add(String.format("%s %,d원으로 계산했어요", per, price.getAmountKrw()));
            }
            if (!c.oneTime() && c.units() > 1) {
                parts.add(String.format("%d개월 최대 %d%s를 %d달로 나눠 한 달 %d%s로 셌어요", PlanAdapter.CAP_MONTHS,
                        c.service().getCap(), unit, PlanAdapter.CAP_MONTHS, c.units(), unit));
            }
            if (price.getBasisNote() != null && !price.getBasisNote().isBlank()) {
                parts.add("근거: " + price.getBasisNote());
            }
        }
        return String.join(". ", parts);
    }

    // ---- 자원 ----

    /**
     * 사는 시군구 → 같은 시도(시도 전체를 맡는 곳, 그다음 가운데 점 직선거리가 가까운 시군구) 순.
     * 전국 공통 자원은 지금 적재된 자료에 없다(resource_regions 에 전국 범위가 없다).
     * 나이가 안 맞거나 끝난(program_status='ended') 자원은 여기서 뺀다.
     */
    List<ResourceCard> resources(String service, RegionEntity home, int age) {
        String sql = """
                SELECT r.resource_id, r.resource_type, r.title, r.display_mode, r.provider_count, r.price_status,
                       r.amount_krw, r.price_unit, r.program_status, r.age_min, r.age_max, r.details_json,
                       s.title AS source_title, s.url AS source_url,
                       rr.sigungu_code, rr.scope, rr.distance_km, g.sigungu, g.centroid_lat, g.centroid_lng
                  FROM resources r
                  JOIN resource_regions rr ON rr.resource_id = r.resource_id
                  JOIN regions g ON g.sigungu_code = rr.sigungu_code
                  JOIN sources s ON s.source_id = r.source_id
                 WHERE r.service_code = :svc AND g.sido = :sido
                   AND (r.program_status IS NULL OR r.program_status <> 'ended')
                """;
        record Hit(int rank, double distance, ResourceCard card) {
        }
        Map<String, Hit> best = new LinkedHashMap<>();
        jdbc.query(sql, Map.of("svc", service, "sido", home.getSido()), rs -> {
            Integer min = rs.getObject("age_min", Integer.class);
            Integer max = rs.getObject("age_max", Integer.class);
            if ((min != null && age < min) || (max != null && age > max)) {
                return;
            }
            boolean atHome = home.getSigunguCode().equals(rs.getString("sigungu_code"));
            String scope = rs.getString("scope");
            int rank;
            String place;
            Double km = null;
            if (atHome && "same_sigungu".equals(scope)) {
                rank = 0;
                place = "same_sigungu";
            } else if (atHome) {
                rank = 1;
                place = "same_sido_wide";
            } else if ("same_sigungu".equals(scope)) {
                rank = 2;
                place = "same_sido";
                BigDecimal stored = rs.getBigDecimal("distance_km");
                km = stored != null ? stored.doubleValue()
                        : distance(home.getCentroidLat(), home.getCentroidLng(), rs.getBigDecimal("centroid_lat"), rs.getBigDecimal("centroid_lng"));
            } else {
                return; // 다른 시군구에 붙은 '시도 전체' 링크는 사는 시군구 링크로 이미 잡힌다
            }
            boolean countOnly = "count_only".equals(rs.getString("display_mode"));
            String status = rs.getString("price_status");
            Integer amount = rs.getObject("amount_krw", Integer.class);
            String unit = rs.getString("price_unit");
            ResourceCard card = new ResourceCard(
                    rs.getString("resource_id"), rs.getString("resource_type"),
                    countOnly ? null : rs.getString("title"), rs.getString("display_mode"),
                    rs.getObject("provider_count", Integer.class), status, priceText(status, amount, unit),
                    "confirmed".equals(status) || "estimated".equals(status) ? amount : null, unit,
                    rs.getString("program_status"), place, rs.getString("sigungu"),
                    km == null ? null : Math.round(km * 10) / 10.0,
                    countOnly ? null : details(rs.getString("details_json")),
                    new Source(rs.getString("source_title"), rs.getString("source_url")));
            Hit hit = new Hit(rank, km == null ? 0 : km, card);
            Hit prev = best.get(card.resourceId());
            if (prev == null || hit.rank() < prev.rank() || (hit.rank() == prev.rank() && hit.distance() < prev.distance())) {
                best.put(card.resourceId(), hit);
            }
        });
        // 같은 곳이 여러 자료에 실려 있으면(예: 청주 자원표와 전국 시설표) 이름이 같은 카드는 앞의 것 하나만 둔다.
        Set<String> titles = new java.util.HashSet<>();
        return best.values().stream()
                .sorted(Comparator.comparingInt(Hit::rank)
                        .thenComparingDouble(Hit::distance)
                        .thenComparing(h -> !"confirmed".equals(h.card().priceStatus())) // 금액이 확정된 것을 앞에
                        .thenComparing(h -> h.card().title() == null ? "" : h.card().title())
                        .thenComparing(h -> h.card().resourceId()))
                .map(Hit::card)
                .filter(card -> card.title() == null || titles.add(card.title().replaceAll("\\s+", "")))
                .toList();
    }

    static String priceText(String status, Integer amount, String unit) {
        if ("confirmed".equals(status)) {
            if (amount == null) {
                return PRICE_TEXT.get("unknown");
            }
            return String.format("%,d원", amount) + (unit == null || unit.isBlank() ? "" : " (" + unit + ")");
        }
        return PRICE_TEXT.getOrDefault(status, PRICE_TEXT.get("unknown"));
    }

    private Map<String, Object> details(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        Map<String, Object> raw = jsonMapper.readValue(json, MAP);
        Map<String, Object> out = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (!INTERNAL_DETAIL_KEYS.contains(k)) {
                out.put(k, v);
            }
        });
        return out;
    }

    /** 두 가운데 점 사이 대권거리(km). 좌표가 없으면 null. */
    static Double distance(BigDecimal lat1, BigDecimal lng1, BigDecimal lat2, BigDecimal lng2) {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) {
            return null;
        }
        double p1 = Math.toRadians(lat1.doubleValue()), p2 = Math.toRadians(lat2.doubleValue());
        double dp = p2 - p1, dl = Math.toRadians(lng2.doubleValue() - lng1.doubleValue());
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
