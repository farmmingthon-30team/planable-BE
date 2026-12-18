package kr.planable.api.budget;

import kr.planable.api.budget.BudgetDtos.BenefitInfo;
import kr.planable.api.budget.BudgetDtos.BenefitInput;
import kr.planable.api.budget.BudgetDtos.BenefitPart;
import kr.planable.api.budget.BudgetDtos.PreviewRequest;
import kr.planable.api.budget.BudgetDtos.PreviewResponse;
import kr.planable.api.budget.BudgetDtos.Row;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ApiWarning;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.BenefitTierEntity;
import kr.planable.api.meta.BenefitTierRepository;
import kr.planable.api.meta.BenefitTypeEntity;
import kr.planable.api.meta.BenefitTypeRepository;
import kr.planable.api.meta.MetaService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class BudgetService {

    private static final String ESTIMATED = "estimated";

    public record Result(PreviewResponse data, List<ApiWarning> warnings) {
    }

    /** 요청 한 줄을 DB 값으로 풀어 둔 것. */
    private record Resolved(BenefitInput input, BenefitTypeEntity type, BenefitTierEntity tier, long monthlyKrw,
                            List<String> adjustments) {
    }

    private final BenefitTypeRepository benefitTypeRepository;
    private final BenefitTierRepository benefitTierRepository;
    private final short validYear;

    public BudgetService(BenefitTypeRepository benefitTypeRepository,
                         BenefitTierRepository benefitTierRepository,
                         @Value("${app.data-version}") String dataVersion) {
        this.benefitTypeRepository = benefitTypeRepository;
        this.benefitTierRepository = benefitTierRepository;
        // MetaService 와 같은 규칙: 적용 연도는 데이터 버전의 연도.
        this.validYear = Short.parseShort(dataVersion.substring(0, 4));
    }

    public Result preview(PreviewRequest req) {
        for (int i = 0; i < req.ratios().size(); i++) {
            checkAllowed(req.ratios().get(i), "ratios[" + i + "]");
        }

        List<Resolved> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        boolean extended = MonthlyLimit.dayActivityExtended(req.benefits().stream()
                .map(b -> new String[]{b.type().strip(), b.tier().strip()}).toList());
        for (int i = 0; i < req.benefits().size(); i++) {
            BenefitInput in = req.benefits().get(i);
            String path = "benefits[" + i + "]";
            String type = in.type().strip();
            if (!seen.add(type)) {
                // 같은 바우처를 두 번 보내면 어느 구간이 맞는지 알 수 없다.
                throw new ApiException(ErrorCode.INVALID_INPUT, "같은 바우처를 두 번 넣었어요", path + ".type");
            }
            BenefitTypeEntity bt = benefitTypeRepository.findById(type)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), path + ".type"));
            MonthlyLimit.requireTier(type, in.tier().strip(), path + ".tier");
            boolean family = MonthlyLimit.familyCaregiver(type, in.familyCaregiver(), path + ".family_caregiver");
            BenefitTierEntity tier = benefitTierRepository
                    .findByBenefitCodeAndTierKeyAndValidYear(type, in.tier().strip(), validYear)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage(), path + ".tier"));
            if (in.ratio() != null) {
                checkAllowed(in.ratio(), path + ".ratio");
            }
            resolved.add(new Resolved(in, bt, tier, MonthlyLimit.of(bt, tier, extended, family),
                    MonthlyLimit.adjustments(bt, extended, family)));
        }
        for (int i = 0; i < resolved.size(); i++) {
            Resolved r = resolved.get(i);
            for (int j = 0; j < req.ratios().size(); j++) {
                int ratio = effectiveRatio(r, req.ratios().get(j));
                if (ratio > r.type().getMaxRatio()) {
                    String field = r.input().ratio() != null ? "benefits[" + i + "].ratio" : "ratios[" + j + "]";
                    throw new ApiException(ErrorCode.RATIO_OUT_OF_RANGE, ErrorCode.RATIO_OUT_OF_RANGE.defaultMessage(), field);
                }
            }
        }

        List<Row> rows = new ArrayList<>();
        for (Integer listRatio : req.ratios()) {
            long budgetSum = 0;
            Long minutesSum = null;
            List<BenefitPart> parts = new ArrayList<>();
            for (Resolved r : resolved) {
                int ratio = effectiveRatio(r, listRatio);
                long monthly = r.monthlyKrw();
                Integer rate = r.type().getUnitPriceKrw();
                long budget = BudgetCalculator.budgetKrw(monthly, ratio);
                Long minutes = BudgetCalculator.careMinutesLost(monthly, ratio, rate);
                parts.add(new BenefitPart(r.type().getBenefitCode(), ratio, budget, minutes));
                budgetSum += budget;
                if (minutes != null) {
                    minutesSum = (minutesSum == null ? 0L : minutesSum) + minutes;
                }
            }
            rows.add(new Row(listRatio, budgetSum, minutesSum, List.copyOf(parts)));
        }

        long monthlySum = resolved.stream().mapToLong(Resolved::monthlyKrw).sum();
        List<Integer> rates = resolved.stream().map(r -> r.type().getUnitPriceKrw())
                .filter(Objects::nonNull).distinct().toList();
        Integer hourlyRate = rates.size() == 1 ? rates.get(0) : null;

        List<BenefitInfo> infos = resolved.stream()
                .map(r -> new BenefitInfo(r.type().getBenefitCode(), r.tier().getTierKey(), r.monthlyKrw(),
                        r.tier().getMonthlyKrw(), r.adjustments(),
                        r.type().getUnitPriceKrw(), r.type().getUnitPriceStatus(), r.tier().getStatus()))
                .toList();

        List<ApiWarning> warnings = new ArrayList<>();
        for (Resolved r : resolved) {
            if (ESTIMATED.equals(r.type().getUnitPriceStatus()) || ESTIMATED.equals(r.tier().getStatus())) {
                warnings.add(new ApiWarning("PRICE_ESTIMATED", r.type().getLabel() + " 금액은 가정 금액이에요"));
            }
        }

        return new Result(new PreviewResponse(rows, monthlySum, hourlyRate, infos), warnings);
    }

    private static int effectiveRatio(Resolved r, int listRatio) {
        return r.input().ratio() != null ? r.input().ratio() : listRatio;
    }

    private static void checkAllowed(Integer ratio, String field) {
        if (!MetaService.ALLOWED_RATIOS.contains(ratio)) {
            throw new ApiException(ErrorCode.RATIO_OUT_OF_RANGE, ErrorCode.RATIO_OUT_OF_RANGE.defaultMessage(), field);
        }
    }
}
