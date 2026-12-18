package kr.planable.api.meta;

import kr.planable.api.common.ApiWarning;
import kr.planable.api.meta.MetaResponses.BenefitItem;
import kr.planable.api.meta.MetaResponses.BenefitTiersResponse;
import kr.planable.api.meta.MetaResponses.CodeLabel;
import kr.planable.api.meta.MetaResponses.DomainOption;
import kr.planable.api.meta.MetaResponses.OptionsResponse;
import kr.planable.api.meta.MetaResponses.RegionItem;
import kr.planable.api.meta.MetaResponses.RegionsResponse;
import kr.planable.api.meta.MetaResponses.ServiceItem;
import kr.planable.api.meta.MetaResponses.ServicesResponse;
import kr.planable.api.meta.MetaResponses.TierItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class MetaService {

    static final String ACTIVITY_SUPPORT = "activity_support";
    static final String DEFAULT_TIER_KEY = "default";
    public static final List<Integer> ALLOWED_RATIOS = List.of(10, 15, 20);
    static final String RATIO_CHANGE_NOTE = "옮길 비율은 1년에 한 번만 바꿀 수 있어요";

    /** DB에 표가 없는 선택지. */
    public enum AgeGroup {
        child("어린이 (6~11세)", 6, 11),
        teen("청소년 (12~17세)", 12, 17),
        youth("청년 (18~39세)", 18, 39),
        middle("중장년 (40~64세)", 40, 64);

        final String label;
        final int minAge;
        final int maxAge;

        AgeGroup(String label, int minAge, int maxAge) {
            this.label = label;
            this.minAge = minAge;
            this.maxAge = maxAge;
        }

        /**
         * 엔진 Case.age 에 넣는 대표 나이. 가정값이다: 구간의 가운데(내림)를 쓴다
         * (child 8 · teen 14 · youth 28 · middle 52). 실제 나이를 받지 않으므로
         * 나이 제한이 있는 품목은 구간 끝에서 판정이 달라질 수 있다.
         */
        public int representativeAge() {
            return (minAge + maxAge) / 2;
        }
    }

    public enum DisabilityType {
        physical("지체"),
        brain_lesion("뇌병변"),
        visual("시각"),
        hearing("청각"),
        speech("언어"),
        intellectual("지적"),
        autism("자폐"),
        mental("정신"),
        kidney("신장"),
        other("그 밖");

        final String label;
        DisabilityType(String label) { this.label = label; }
    }

    public enum Severity {
        severe("심한 장애"),
        mild("심하지 않은 장애"),
        unknown("잘 모르겠어요");

        final String label;
        Severity(String label) { this.label = label; }
    }

    public record Result<T>(T data, List<ApiWarning> warnings) {
    }

    private final GlossaryTermRepository glossaryTerms;
    private final DomainRepository domainRepository;
    private final ServiceRepository serviceRepository;
    private final RegionRepository regionRepository;
    private final BenefitTypeRepository benefitTypeRepository;
    private final BenefitTierRepository benefitTierRepository;
    private final short validYear;
    private final NamedParameterJdbcTemplate jdbc;

    public MetaService(DomainRepository domainRepository,
                       ServiceRepository serviceRepository,
                       RegionRepository regionRepository,
                       BenefitTypeRepository benefitTypeRepository,
                       BenefitTierRepository benefitTierRepository,
                       NamedParameterJdbcTemplate jdbc,
                       GlossaryTermRepository glossaryTerms,
                       @Value("${app.data-version}") String dataVersion) {
        this.jdbc = jdbc;
        this.glossaryTerms = glossaryTerms;
        this.domainRepository = domainRepository;
        this.serviceRepository = serviceRepository;
        this.regionRepository = regionRepository;
        this.benefitTypeRepository = benefitTypeRepository;
        this.benefitTierRepository = benefitTierRepository;
        // 적용 연도는 데이터 버전(YYYY-MM-DD)의 연도를 따른다. 코드에 연도를 적지 않기 위함.
        this.validYear = Short.parseShort(dataVersion.substring(0, 4));
    }

    public OptionsResponse options() {
        List<DomainOption> domains = domainRepository.findAllByOrderBySortOrderAsc().stream()
                .map(d -> new DomainOption(d.getDomainCode(), d.getLabel(), d.getIcon(), d.getSortOrder()))
                .toList();
        return new OptionsResponse(
                Arrays.stream(AgeGroup.values()).map(v -> new CodeLabel(v.name(), v.label)).toList(),
                Arrays.stream(DisabilityType.values()).map(v -> new CodeLabel(v.name(), v.label)).toList(),
                Arrays.stream(Severity.values()).map(v -> new CodeLabel(v.name(), v.label)).toList(),
                domains);
    }

    public Result<RegionsResponse> regions(String sido) {
        List<String> sidoList = regionRepository.findSidoList();
        List<RegionEntity> rows = (sido == null || sido.isBlank())
                ? regionRepository.findAllByOrderBySigunguCodeAsc()
                : regionRepository.findBySidoOrderBySigunguCodeAsc(sido.strip());
        List<RegionItem> items = rows.stream()
                .map(r -> new RegionItem(r.getSigunguCode(), r.getSido(), r.getSigungu(), r.isPilot(), r.isProgramLevel()))
                .toList();
        List<ApiWarning> warnings = new ArrayList<>();
        if (sidoList.isEmpty()) {
            warnings.add(new ApiWarning("REGION_DATA_EMPTY", "지역 자료를 아직 넣지 않았어요"));
        }
        return new Result<>(new RegionsResponse(sidoList, items), warnings);
    }

    public BenefitTiersResponse benefitTiers() {
        List<BenefitTierEntity> allTiers = benefitTierRepository.findByValidYearOrderByTierIdAsc(validYear);

        // 42만 원: 월 급여액이 아니라 20%를 옮겼을 때 1인 월평균 개인예산액으로 알려진 예시 값(근거는 언론 보도뿐).
        // 필드는 남기되 예시라고 표시하고, 안내 글(DB)은 「구간을 확인해 주세요」로 시작한다. 계산에는 쓰지 않는다.
        BenefitTierEntity example = allTiers.stream()
                .filter(t -> ACTIVITY_SUPPORT.equals(t.getBenefitCode()) && DEFAULT_TIER_KEY.equals(t.getTierKey()))
                .findFirst()
                .orElse(null);
        Integer defaultBudget = example == null ? null : example.getMonthlyKrw();
        String exampleSource = example == null || example.getSourceId() == null ? null
                : jdbc.query("SELECT title FROM sources WHERE source_id = :id", Map.of("id", example.getSourceId()),
                        rs -> rs.next() ? rs.getString(1) : null);

        Map<String, List<BenefitTierEntity>> byBenefit = allTiers.stream()
                .filter(t -> !isActivityDefault(t))
                .collect(Collectors.groupingBy(BenefitTierEntity::getBenefitCode));

        List<BenefitItem> benefits = benefitTypeRepository.findAll().stream()
                .sorted(Comparator.comparing((BenefitTypeEntity b) -> !ACTIVITY_SUPPORT.equals(b.getBenefitCode()))
                        .thenComparing(BenefitTypeEntity::getBenefitCode))
                .map(b -> {
                    List<BenefitTierEntity> tiers = new ArrayList<>(byBenefit.getOrDefault(b.getBenefitCode(), List.of()));
                    if (ACTIVITY_SUPPORT.equals(b.getBenefitCode())) {
                        tiers.sort(Comparator.comparingInt(MetaService::numericKey)
                                .thenComparing(BenefitTierEntity::getTierId));
                    }
                    List<TierItem> tierItems = tiers.stream()
                            .map(t -> new TierItem(t.getTierKey(),
                                    t.getHours() == null ? null : t.getHours().intValue(), t.getHoursStatus(),
                                    t.getMonthlyKrw(), t.getMonthlyKrwExtended(), t.getStatus(), t.getCopayNote(),
                                    t.getScoreRange()))
                            .toList();
                    return new BenefitItem(b.getBenefitCode(), b.getLabel(), b.getUnitName(), b.getUnitPriceKrw(),
                            b.getUnitPriceStatus(), b.getUnitPriceNote(),
                            b.getMaxRatio(), ALLOWED_RATIOS, tierItems);
                })
                .toList();

        return new BenefitTiersResponse(benefits, defaultBudget, example != null,
                example == null ? null : example.getCopayNote(), exampleSource, RATIO_CHANGE_NOTE);
    }

    public MetaResponses.GlossaryResponse glossary(String query) {
        var terms = query == null || query.isBlank()
                ? glossaryTerms.findAllByOrderByTermAsc()
                : glossaryTerms.findByTermContainingOrderByTermAsc(query.strip());
        var items = terms.stream().map(GlossaryTermEntity::toItem).toList();
        return new MetaResponses.GlossaryResponse(items, items.size());
    }

    public ServicesResponse services() {
        return new ServicesResponse(serviceRepository.findAllByOrderByServiceCodeAsc().stream()
                .map(s -> new ServiceItem(s.getServiceCode(), s.getLabel(), s.getDomainCode(), s.getKind(), s.getScope()))
                .toList());
    }

    /**
     * 활동지원의 default 행만 뺀다. 방과후활동은 default 가 유일한 실제 구간이라 남긴다.
     */
    private static boolean isActivityDefault(BenefitTierEntity t) {
        return ACTIVITY_SUPPORT.equals(t.getBenefitCode()) && DEFAULT_TIER_KEY.equals(t.getTierKey());
    }

    private static int numericKey(BenefitTierEntity t) {
        try {
            return Integer.parseInt(t.getTierKey());
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }
}
