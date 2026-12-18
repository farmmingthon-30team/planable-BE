package kr.planable.api.plan;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.budget.MonthlyLimit;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.BenefitTierEntity;
import kr.planable.api.meta.BenefitTierRepository;
import kr.planable.api.meta.BenefitTypeEntity;
import kr.planable.api.meta.BenefitTypeRepository;
import kr.planable.api.meta.DomainEntity;
import kr.planable.api.meta.DomainRepository;
import kr.planable.api.meta.MetaService;
import kr.planable.api.meta.RegionEntity;
import kr.planable.api.meta.RegionRepository;
import kr.planable.api.meta.ServiceEntity;
import kr.planable.api.meta.ServicePriceEntity;
import kr.planable.api.meta.ServicePriceRepository;
import kr.planable.api.meta.ServiceRepository;
import kr.planable.api.plan.PlanDtos.BenefitIn;
import kr.planable.api.plan.PlanDtos.NeedIn;
import kr.planable.api.plan.PlanDtos.PlanInput;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * PlanInput → 엔진 Case 변환. 변환 규칙은 전부 DB 에서 읽는다
 * (domains.engine_axis, services.eff·mob·cap, service_prices, benefit_types·benefit_tiers, other_programs).
 * 엔진에는 DB 자격증명을 주지 않고 계산할 값만 보낸다.
 */
@Component
@Transactional(readOnly = true)
public class PlanAdapter {

    static final String ACTIVITY_SUPPORT = "activity_support";
    /** 이동 효과(services.mob)를 더할 생활 영역. 그 영역의 engine_axis 를 DB 에서 읽는다. */
    static final String MOBILITY_DOMAIN = "mobility";
    static final String PROGRAM_KEY_PREFIX = "prog:";

    /** 우리 바우처 코드 → engine.VOUCHERS 이름. 엔진 상수와 맞추는 표라 DB 에 둘 곳이 없다. */
    static final Map<String, String> ENGINE_VOUCHER_KIND = Map.of(
            "activity_support", "activity",
            "day_activity", "day",
            "after_school", "after_school",
            "dev_rehab", "rehab");

    /** 6개월 cap 을 한 달 수량으로 바꿀 때 쓰는 개월 수. services.cap 주석('6개월 최대 수량')을 따른다. */
    static final int CAP_MONTHS = 6;
    /** 확정 금액 합계에 넣는 가격 상태. inquire·unknown 은 '확인 필요'로 따로 둔다. */
    static final Set<String> PRICED = Set.of("confirmed", "estimated");

    // ---- 변환 결과 ----

    /** monthlyKrw: 계산에 쓰는 월 한도액(확장형·가족 조정 뒤, MonthlyLimit). 구간 원래 값은 tier().getMonthlyKrw(). */
    public record ResolvedBenefit(int index, BenefitIn input, BenefitTypeEntity type, BenefitTierEntity tier, String engineKind,
                                  long monthlyKrw) {
        boolean flexible() {
            return input.ratio() == null;
        }

        int ratio(int flexibleRatio) {
            return flexible() ? flexibleRatio : input.ratio();
        }
    }

    public record Candidate(ServiceEntity service, ServicePriceEntity price, int units, long priceKrw, long upperKrw,
                            boolean oneTime, double[] effects) {
        String priceStatus() {
            return price == null ? "unknown" : price.getPriceStatus();
        }

        boolean priced() {
            return PRICED.contains(priceStatus());
        }
    }

    public record ProgramRow(String programId, String name, String level, String target, String howToApply,
                             String why, String matchMethod, String source, String serviceCode, String relation) {
    }

    public record Prepared(
            int age,
            String regionCode,
            boolean pilot,
            List<ResolvedBenefit> benefits,
            int careRate,
            long careMinutes,
            double[] goals,
            double[] weights,
            List<NeedIn> needs,
            Map<String, ServiceEntity> services,
            Map<String, Integer> domainAxis,
            List<Candidate> candidates,
            Set<String> trimmed,
            Set<String> excluded,
            Set<String> axisPinned,
            List<String> fixed,
            Set<String> unpriced,
            List<ProgramRow> programs,
            int minimumCare,
            int travelLimit,
            int maxOutOfPocket,
            Integer maximumWaitDays,
            List<String> disabilityTypes) {

        boolean hasFlexibleRatio() {
            return benefits.stream().anyMatch(ResolvedBenefit::flexible);
        }

        /** 모든 바우처의 ratio 를 비운(엔진에 넘길 비율을 밖에서 정하는) 사본. /simulate/ratios 가 비율마다 다시 계산할 때 쓴다. */
        Prepared withAllRatiosOpen() {
            List<ResolvedBenefit> open = benefits.stream()
                    .map(b -> new ResolvedBenefit(b.index(), new PlanDtos.BenefitIn(b.input().type(), b.input().tier(),
                            b.input().planType(), b.input().incomeGrade(), null, b.input().familyCaregiver()),
                            b.type(), b.tier(), b.engineKind(), b.monthlyKrw()))
                    .toList();
            return new Prepared(age, regionCode, pilot, open, careRate, careMinutes, goals, weights, needs, services,
                    domainAxis, candidates, trimmed, excluded, axisPinned, fixed, unpriced, programs,
                    minimumCare, travelLimit, maxOutOfPocket, maximumWaitDays, disabilityTypes);
        }

        Candidate candidate(String serviceCode) {
            return candidates.stream().filter(c -> c.service().getServiceCode().equals(serviceCode)).findFirst().orElse(null);
        }
    }

    private final DomainRepository domainRepository;
    private final ServiceRepository serviceRepository;
    private final ServicePriceRepository priceRepository;
    private final RegionRepository regionRepository;
    private final BenefitTypeRepository benefitTypeRepository;
    private final BenefitTierRepository benefitTierRepository;
    private final NamedParameterJdbcTemplate jdbc;
    private final short validYear;
    private final int maxPackages;

    public PlanAdapter(DomainRepository domainRepository,
                       ServiceRepository serviceRepository,
                       ServicePriceRepository priceRepository,
                       RegionRepository regionRepository,
                       BenefitTypeRepository benefitTypeRepository,
                       BenefitTierRepository benefitTierRepository,
                       NamedParameterJdbcTemplate jdbc,
                       @Value("${app.data-version}") String dataVersion,
                       @Value("${app.engine.max-packages}") int maxPackages) {
        this.domainRepository = domainRepository;
        this.serviceRepository = serviceRepository;
        this.priceRepository = priceRepository;
        this.regionRepository = regionRepository;
        this.benefitTypeRepository = benefitTypeRepository;
        this.benefitTierRepository = benefitTierRepository;
        this.jdbc = jdbc;
        this.validYear = Short.parseShort(dataVersion.substring(0, 4));
        this.maxPackages = maxPackages;
    }

    public Prepared prepare(PlanInput in) {
        // ---- 기준 표 ----
        Map<String, Integer> axis = domainRepository.findAll().stream()
                .collect(Collectors.toMap(DomainEntity::getDomainCode, d -> d.getEngineAxis().intValue()));
        int axes = axis.values().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
        Map<String, ServiceEntity> services = serviceRepository.findAllByOrderByServiceCodeAsc().stream()
                .collect(Collectors.toMap(ServiceEntity::getServiceCode, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<String, ServicePriceEntity> prices = new HashMap<>();
        for (ServicePriceEntity p : priceRepository.findAllByOrderByPriceIdAsc()) {
            prices.put(p.getServiceCode(), p); // 같은 품목에 여러 행이면 price_id 가 가장 큰(나중) 행
        }

        // ---- profile ----
        var profile = in.profile();
        MetaService.AgeGroup ageGroup = parseEnum(MetaService.AgeGroup.class, profile.ageGroup(), "profile.age_group");
        List<String> disabilityTypes = profile.disabilityTypes() == null ? List.of() : profile.disabilityTypes();
        for (int i = 0; i < disabilityTypes.size(); i++) {
            parseEnum(MetaService.DisabilityType.class, disabilityTypes.get(i), "profile.disability_types[" + i + "]");
        }
        if (profile.severity() != null) {
            parseEnum(MetaService.Severity.class, profile.severity(), "profile.severity");
        }
        RegionEntity region = regionRepository.findBySidoAndSigungu(profile.sido().strip(), profile.sigungu().strip())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), "profile.sigungu"));
        int age = ageGroup.representativeAge();

        // ---- benefits ----
        List<ResolvedBenefit> benefits = new ArrayList<>();
        Set<String> seenTypes = new HashSet<>();
        boolean dayActivityExtended = MonthlyLimit.dayActivityExtended(in.benefits().stream()
                .map(b -> new String[]{b.type() == null ? "" : b.type().strip(), b.tierKey() == null ? "" : b.tierKey()}).toList());
        for (int i = 0; i < in.benefits().size(); i++) {
            BenefitIn b = in.benefits().get(i);
            String path = "benefits[" + i + "]";
            String type = b.type().strip();
            if (!seenTypes.add(type)) {
                throw new ApiException(ErrorCode.INVALID_INPUT, "같은 바우처를 두 번 넣었어요", path + ".type");
            }
            BenefitTypeEntity bt = benefitTypeRepository.findById(type)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), path + ".type"));
            String engineKind = ENGINE_VOUCHER_KIND.get(type);
            if (engineKind == null) {
                throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, ErrorCode.UNSUPPORTED_VALUE.defaultMessage(), path + ".type");
            }
            String tierKey = b.tierKey();
            if (tierKey == null) {
                throw new ApiException(ErrorCode.INVALID_INPUT, ErrorCode.INVALID_INPUT.defaultMessage(), path + ".tier");
            }
            MonthlyLimit.requireTier(type, tierKey, path + ".tier");
            boolean family = MonthlyLimit.familyCaregiver(type, b.familyCaregiver(), path + ".family_caregiver");
            BenefitTierEntity tier = benefitTierRepository.findByBenefitCodeAndTierKeyAndValidYear(type, tierKey, validYear)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), path + ".tier"));
            if (b.ratio() != null && (!MetaService.ALLOWED_RATIOS.contains(b.ratio()) || b.ratio() > bt.getMaxRatio())) {
                throw new ApiException(ErrorCode.RATIO_OUT_OF_RANGE, ErrorCode.RATIO_OUT_OF_RANGE.defaultMessage(), path + ".ratio");
            }
            benefits.add(new ResolvedBenefit(i, b, bt, tier, engineKind, MonthlyLimit.of(bt, tier, dayActivityExtended, family)));
        }
        BenefitTypeEntity activityType = benefitTypeRepository.findById(ACTIVITY_SUPPORT)
                .orElseThrow(() -> new IllegalStateException("benefit_types 에 activity_support 가 없음"));
        if (activityType.getUnitPriceKrw() == null) {
            throw new IllegalStateException("activity_support 시간당 단가가 없음");
        }
        int careRate = activityType.getUnitPriceKrw();
        long careMinutes = benefits.stream()
                .filter(b -> ACTIVITY_SUPPORT.equals(b.type().getBenefitCode()))
                .mapToLong(b -> BudgetCalculator.totalCareMinutes(b.monthlyKrw(), careRate))
                .sum();

        // ---- needs → goals ----
        List<NeedIn> needs = new ArrayList<>();
        double[] goals = new double[axes];
        for (int i = 0; i < in.needs().size(); i++) {
            NeedIn n = in.needs().get(i);
            if (!Boolean.TRUE.equals(n.confirmed())) {
                continue; // 확인하지 않은 욕구는 계산에 넣지 않는다.
            }
            String path = "needs[" + i + "]";
            Integer a = axis.get(n.domain().strip());
            if (a == null) {
                throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, ErrorCode.UNSUPPORTED_VALUE.defaultMessage(), path + ".domain");
            }
            if (n.item() != null && !n.item().isBlank() && !services.containsKey(n.item().strip())) {
                throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, ErrorCode.UNSUPPORTED_VALUE.defaultMessage(), path + ".item");
            }
            // 가정: 확인된 욕구 1개 = 그 축 목표 1.0. 같은 축에 둘이면 2.0.
            goals[a] += 1.0;
            needs.add(n);
        }
        if (needs.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "확인한 목표가 하나도 없어요", "needs");
        }
        Integer mobilityAxis = axis.get(MOBILITY_DOMAIN);
        if (Boolean.TRUE.equals(in.mobilityDifficulty()) && mobilityAxis != null) {
            // 가정: 이동이 어렵다고 했으면 이동 축에 목표가 적어도 1.0 있다.
            goals[mobilityAxis] = Math.max(goals[mobilityAxis], 1.0);
        }

        // ---- priority → weights ----
        List<String> priority = in.priority() == null ? List.of() : in.priority();
        double[] weights = new double[axes];
        Arrays.fill(weights, 1.0); // 가정: 순위에 없는 목표 축도 기본 가중치 1
        for (int i = 0; i < priority.size(); i++) {
            Integer a = axis.get(priority.get(i) == null ? "" : priority.get(i).strip());
            if (a == null) {
                throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, ErrorCode.UNSUPPORTED_VALUE.defaultMessage(), "priority[" + i + "]");
            }
            // 가정: 1순위가 가장 크게(n, n-1, …, 1). 같은 축의 여러 영역은 가장 높은 순위를 쓴다.
            weights[a] = Math.max(weights[a], 1.0 + (priority.size() - i));
        }

        // ---- locks ----
        List<String> fixed = codes(in.locks() == null ? null : in.locks().fixed(), services, "locks.fixed");
        Set<String> excluded = new LinkedHashSet<>(codes(in.locks() == null ? null : in.locks().excluded(), services, "locks.excluded"));
        if (!Collections.disjoint(fixed, excluded)) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "같은 품목을 고정하고 빼려고 했어요", "locks");
        }

        // ---- 후보 품목 고르기 (MAX_PACKAGES 안으로) ----
        LinkedHashSet<String> order = new LinkedHashSet<>(fixed);
        for (NeedIn n : needs) {                                              // ① 욕구에 걸린 품목
            if (n.item() != null && !n.item().isBlank()) {
                order.add(n.item().strip());
            } else {
                services.values().stream().filter(s -> s.getDomainCode().equals(n.domain().strip()))
                        .forEach(s -> order.add(s.getServiceCode()));
            }
        }
        for (String domain : priority) {                                      // ② 우선순위 상위 영역의 품목
            services.values().stream().filter(s -> s.getDomainCode().equals(domain.strip()))
                    .forEach(s -> order.add(s.getServiceCode()));
        }
        services.keySet().stream()                                            // ③ 가격이 확정인 품목
                .filter(code -> prices.get(code) != null && "confirmed".equals(prices.get(code).getPriceStatus()))
                .forEach(order::add);
        order.removeAll(excluded);

        // need 가 품목을 지목한 축에서는 어느 need 도 요구하지 않은 품목을 뺀다(need 단위 규칙).
        //   남긴다: 지목한 품목 + 도메인만 적은 need 의 그 도메인 품목 전부 + 고정 품목
        //   뺀다  : 그 축에서 어느 need 도 요구하지 않은 품목. 지목이 없는 축은 그대로 둔다.
        // 이용계획서는 지자체와 합의하는 문서라서, 이용자가 적은 품목이 같은 축의 다른 품목으로 바뀌면 안 된다.
        Set<String> requested = new LinkedHashSet<>(fixed);
        Set<Integer> pinnedAxes = new HashSet<>();
        for (NeedIn n : needs) {
            if (n.item() != null && !n.item().isBlank()) {
                String code = n.item().strip();
                requested.add(code);
                pinnedAxes.add(axis.get(services.get(code).getDomainCode()));
            } else {
                services.values().stream().filter(s -> s.getDomainCode().equals(n.domain().strip()))
                        .forEach(s -> requested.add(s.getServiceCode()));
            }
        }
        Set<String> axisPinned = new LinkedHashSet<>();
        for (String code : order) {
            if (!requested.contains(code) && pinnedAxes.contains(axis.get(services.get(code).getDomainCode()))) {
                axisPinned.add(code);
            }
        }
        order.removeAll(axisPinned);

        List<Candidate> candidates = new ArrayList<>();
        Set<String> trimmed = new LinkedHashSet<>();
        Set<String> unpriced = new LinkedHashSet<>();
        for (String code : order) {
            if (candidates.size() >= maxPackages) {
                trimmed.add(code);
                continue;
            }
            Candidate c = candidate(services.get(code), prices.get(code), axis, mobilityAxis, axes);
            if (!c.priced()) {
                unpriced.add(code);
            }
            candidates.add(c);
        }

        // ---- 먼저 알아볼 제도 (④ 는 엔진의 welfare.match() 가 남는 자리까지 붙인다) ----
        Set<String> programServices = new LinkedHashSet<>();
        candidates.forEach(c -> programServices.add(c.service().getServiceCode()));
        List<ProgramRow> programs = programs(programServices, region.getSigunguCode(), age, disabilityTypes, Set.of("first"));

        // ---- constraints ----
        Map<String, Object> cons = in.constraints() == null ? Map.of() : in.constraints();
        // 키 이름은 노션 스키마에 정해져 있지 않아 어댑터가 정한 것이다(확인 필요). 없으면 제한 없음/0.
        int minimumCare = nonNegativeInt(cons, "min_care_minutes", 0); // 남겨 둘 최소 돌봄 분. 모자라면 엔진이 care_gap 으로 보류
        int travelLimit = nonNegativeInt(cons, "travel_limit_minutes", 0);
        int maxOutOfPocket = nonNegativeInt(cons, "max_out_of_pocket_krw", 0);
        Integer maximumWaitDays = cons.containsKey("max_wait_days") ? nonNegativeInt(cons, "max_wait_days", 0) : null;

        return new Prepared(age, region.getSigunguCode(), region.isPilot(), benefits, careRate, careMinutes, goals, weights, needs,
                services, axis, candidates, trimmed, excluded, axisPinned, fixed, unpriced, programs,
                minimumCare, travelLimit, maxOutOfPocket, maximumWaitDays, List.copyOf(disabilityTypes));
    }

    /** flexibleRatio 는 ratio 가 null 인 바우처에 쓸 비율. */
    public Map<String, Object> solveRequest(Prepared p, int flexibleRatio) {
        List<EngineDtos.Voucher> vouchers = p.benefits().stream()
                .map(b -> new EngineDtos.Voucher(b.engineKind(), Math.toIntExact(b.monthlyKrw()),
                        b.ratio(flexibleRatio) * 100)) // 퍼센트 → basis point
                .toList();
        List<EngineDtos.Item> items = p.candidates().stream()
                .map(c -> new EngineDtos.Item(
                        c.service().getServiceCode(),
                        Math.toIntExact(c.priceKrw()),
                        Math.toIntExact(c.upperKrw()),
                        toList(c.effects()),
                        0,              // 이동 시간 자료 없음(가정: 0분)
                        "allow",        // eligibility_rules 를 아직 적재하지 않음(확인 필요)
                        Boolean.TRUE,   // 가정: 지역 이용 가능(resources 미적재)
                        Boolean.TRUE,   // 가정: 접근 가능
                        c.priced(),
                        "service_prices:" + (c.price() == null || c.price().getSourceId() == null ? "none" : c.price().getSourceId()),
                        false,
                        0,              // 가정: 대기 0일
                        c.units(),
                        c.oneTime(),
                        0))
                .toList();
        EngineDtos.Case kase = new EngineDtos.Case(
                "plan", p.age(), p.regionCode(), vouchers,
                Math.toIntExact(p.careMinutes()), p.minimumCare(), p.careRate(),
                toList(p.weights()), toList(p.goals()), p.travelLimit(), items,
                p.fixed(), List.of(), toList(new double[p.goals().length]),
                p.maximumWaitDays(), p.maxOutOfPocket());
        List<EngineDtos.Program> programs = p.programs().stream()
                .map(r -> {
                    double[] eff = new double[p.goals().length];
                    ServiceEntity s = p.services().get(r.serviceCode());
                    eff[p.domainAxis().get(s.getDomainCode())] = 1.0; // 가정: 연결 품목 축에 1.0
                    // 자격·정원·접근·중복 여부는 DB 에 없다 → null 이면 welfare.match() 가 verify 로 돌린다.
                    return new EngineDtos.Program(PROGRAM_KEY_PREFIX + r.programId(), toList(eff),
                            null, null, null, null, null, null, 0,
                            r.source() == null ? "other_programs" : r.source(), "");
                })
                .toList();
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("case", kase);
        req.put("programs", programs);
        return req;
    }

    // ---- helpers ----

    private Candidate candidate(ServiceEntity s, ServicePriceEntity price, Map<String, Integer> axis,
                                Integer mobilityAxis, int axes) {
        boolean oneTime = "purchase".equals(s.getKind());
        String unit = price == null ? null : price.getUnit();
        // 가정: '회' 단위 서비스는 6개월 cap 을 6으로 나눈 횟수를 한 달에 쓴다(발달재활 24 → 월 4회 = 26만 원).
        // 그 밖(월·10시간·점·개)은 한 단위.
        int units = (!oneTime && "회".equals(unit)) ? Math.max(1, s.getCap() / CAP_MONTHS) : 1;
        long unitPrice = price == null || price.getAmountKrw() == null ? 0 : price.getAmountKrw();
        long unitUpper = price == null ? unitPrice
                : Math.max(unitPrice, price.getRangeMaxKrw() == null ? unitPrice : price.getRangeMaxKrw());
        double[] effects = new double[axes];
        // 가정: 패키지 효과 = 자기 영역 축에 eff, 이동 축에 mob.
        effects[axis.get(s.getDomainCode())] += s.getEff().doubleValue();
        if (mobilityAxis != null) {
            effects[mobilityAxis] += s.getMob().doubleValue();
        }
        return new Candidate(s, price, units, unitPrice * units, unitUpper * units, oneTime, effects);
    }

    /**
     * 품목에 걸린 제도 중 그 지역에서 받을 수 있는 것(지역이 없는 제도는 전국). 나이·장애 유형이 안 맞으면 뺀다.
     * relations: program_service_links.relation 중 무엇을 볼지(first · check · cannot_combine).
     */
    List<ProgramRow> programs(Set<String> serviceCodes, String sigunguCode, int age, List<String> disabilityTypes,
                              Set<String> relations) {
        if (serviceCodes.isEmpty()) {
            return List.of();
        }
        String sql = """
                SELECT p.program_id, p.name, p.level, p.target, p.how_to_apply, p.target_disability_types,
                       p.age_min, p.age_max, COALESCE(s.title, p.source_id) AS source,
                       l.service_code, l.match_method, l.why, l.relation
                  FROM program_service_links l
                  JOIN other_programs p ON p.program_id = l.program_id
                  LEFT JOIN sources s ON s.source_id = p.source_id
                 WHERE l.relation IN (:rels)
                   AND l.service_code IN (:codes)
                   AND (NOT EXISTS (SELECT 1 FROM program_regions r WHERE r.program_id = p.program_id)
                        OR EXISTS (SELECT 1 FROM program_regions r WHERE r.program_id = p.program_id AND r.sigungu_code = :sg))
                 ORDER BY CASE l.match_method WHEN 'reviewed' THEN 0 ELSE 1 END, p.program_id, l.service_code
                """;
        Map<String, ProgramRow> byId = new LinkedHashMap<>();
        jdbc.query(sql, Map.of("codes", serviceCodes, "sg", sigunguCode, "rels", relations), rs -> {
            Integer min = (Integer) rs.getObject("age_min", Integer.class);
            Integer max = (Integer) rs.getObject("age_max", Integer.class);
            if ((min != null && age < min) || (max != null && age > max)) {
                return;
            }
            String types = rs.getString("target_disability_types");
            if (types != null && !types.isBlank() && !disabilityTypes.isEmpty()) {
                Set<String> target = Arrays.stream(types.split(",")).map(String::strip).collect(Collectors.toSet());
                if (Collections.disjoint(target, disabilityTypes)) {
                    return;
                }
            }
            byId.putIfAbsent(rs.getString("program_id"), new ProgramRow(
                    rs.getString("program_id"), rs.getString("name"), rs.getString("level"), rs.getString("target"),
                    rs.getString("how_to_apply"), rs.getString("why"), rs.getString("match_method"),
                    rs.getString("source"), rs.getString("service_code"), rs.getString("relation")));
        });
        return List.copyOf(byId.values());
    }

    private static List<String> codes(List<String> raw, Map<String, ServiceEntity> services, String field) {
        if (raw == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            String code = raw.get(i) == null ? "" : raw.get(i).strip();
            if (!services.containsKey(code)) {
                throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, ErrorCode.UNSUPPORTED_VALUE.defaultMessage(), field + "[" + i + "]");
            }
            if (!out.contains(code)) {
                out.add(code);
            }
        }
        return out;
    }

    private static int nonNegativeInt(Map<String, Object> cons, String key, int fallback) {
        Object v = cons.get(key);
        if (v == null) {
            return fallback;
        }
        if (v instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() == Math.rint(n.doubleValue())
                && n.doubleValue() <= Integer.MAX_VALUE) {
            return n.intValue();
        }
        throw new ApiException(ErrorCode.INVALID_INPUT, ErrorCode.INVALID_INPUT.defaultMessage(), "constraints." + key);
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, String field) {
        try {
            return Enum.valueOf(type, raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.UNSUPPORTED_VALUE, ErrorCode.UNSUPPORTED_VALUE.defaultMessage(), field);
        }
    }

    private static List<Double> toList(double[] values) {
        return Arrays.stream(values).boxed().toList();
    }
}
