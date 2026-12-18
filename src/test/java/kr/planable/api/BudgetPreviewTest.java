package kr.planable.api;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.meta.BenefitTierEntity;
import kr.planable.api.meta.BenefitTierRepository;
import kr.planable.api.meta.BenefitTypeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class BudgetPreviewTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    BenefitTierRepository tierRepository;

    @Autowired
    BenefitTypeRepository typeRepository;

    @Value("${app.data-version}")
    String dataVersion;

    private ResultActions preview(String body) throws Exception {
        return mockMvc.perform(post("/api/budget/preview").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void 활동지원_8구간_비율별_전환액과_줄어드는_시간() throws Exception {
        // tier 를 숫자로 보낸다.
        preview("""
                {"benefits":[{"type":"activity_support","tier":8}],"ratios":[10,15,20]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.rows", hasSize(3)))
                .andExpect(jsonPath("$.data.rows[0].ratio").value(10))
                .andExpect(jsonPath("$.data.rows[0].budget_krw").value(466500))
                .andExpect(jsonPath("$.data.rows[0].care_minutes_lost").value(1621))
                .andExpect(jsonPath("$.data.rows[1].ratio").value(15))
                .andExpect(jsonPath("$.data.rows[1].budget_krw").value(699750))
                .andExpect(jsonPath("$.data.rows[1].care_minutes_lost").value(2431))
                .andExpect(jsonPath("$.data.rows[2].ratio").value(20))
                .andExpect(jsonPath("$.data.rows[2].budget_krw").value(933000))
                .andExpect(jsonPath("$.data.rows[2].care_minutes_lost").value(3241))
                .andExpect(jsonPath("$.data.monthly_benefit_krw").value(4665000))
                .andExpect(jsonPath("$.data.hourly_rate_krw").value(17270))
                .andExpect(jsonPath("$.data.benefits[0].unit_price_status").value("confirmed"))
                .andExpect(jsonPath("$.warnings", hasSize(0)))
                .andExpect(jsonPath("$.meta.engine_version").value("2.1.0"));
    }

    @Test
    void 반올림_함수_하나로_세_줄_숫자가_나온다() {
        assertThat(BudgetCalculator.careMinutesLost(4_665_000, 10, 17_270)).isEqualTo(1621L);
        assertThat(BudgetCalculator.careMinutesLost(4_665_000, 15, 17_270)).isEqualTo(2431L);
        assertThat(BudgetCalculator.careMinutesLost(4_665_000, 20, 17_270)).isEqualTo(3241L);
        assertThat(BudgetCalculator.careMinutesLost(4_665_000, 20, null)).isNull();
    }

    @Test
    void 문장용_시간_글은_1시간_미만만_분으로_쓴다() {
        assertThat(BudgetCalculator.durationText(45)).isEqualTo("45분");
        assertThat(BudgetCalculator.durationText(330)).isEqualTo("5.5시간");
        assertThat(BudgetCalculator.durationText(1620)).isEqualTo("27시간");
        assertThat(BudgetCalculator.durationText(619)).isEqualTo("10.3시간");
        assertThat(BudgetCalculator.durationText(1140)).isEqualTo("19시간");
    }

    @Test
    void 활동지원_10퍼센트와_주간활동_20퍼센트를_함께_보내면_각각_계산해_합산한다() throws Exception {
        short year = Short.parseShort(dataVersion.substring(0, 4));
        BenefitTierEntity day = tierRepository.findByBenefitCodeAndTierKeyAndValidYear("day_activity", "basic", year).orElseThrow();
        BenefitTierEntity act = tierRepository.findByBenefitCodeAndTierKeyAndValidYear("activity_support", "8", year).orElseThrow();
        Integer dayRate = typeRepository.findById("day_activity").orElseThrow().getUnitPriceKrw();
        Integer actRate = typeRepository.findById("activity_support").orElseThrow().getUnitPriceKrw();

        long actBudget = BudgetCalculator.budgetKrw(act.getMonthlyKrw(), 10);
        long dayBudget = BudgetCalculator.budgetKrw(day.getMonthlyKrw(), 20);
        long actMin = BudgetCalculator.careMinutesLost(act.getMonthlyKrw(), 10, actRate);
        long dayMin = BudgetCalculator.careMinutesLost(day.getMonthlyKrw(), 20, dayRate);

        preview("""
                {"benefits":[{"type":"activity_support","tier":"8","ratio":10},
                             {"type":"day_activity","tier":"basic","ratio":20}],
                 "ratios":[10]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows", hasSize(1)))
                .andExpect(jsonPath("$.data.rows[0].by_benefit", hasSize(2)))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[0].type").value("activity_support"))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[0].ratio").value(10))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[0].budget_krw").value(actBudget))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[0].care_minutes_lost").value(actMin))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[1].type").value("day_activity"))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[1].ratio").value(20))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[1].budget_krw").value(dayBudget))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[1].care_minutes_lost").value(dayMin))
                .andExpect(jsonPath("$.data.rows[0].budget_krw").value(actBudget + dayBudget))
                .andExpect(jsonPath("$.data.rows[0].care_minutes_lost").value(actMin + dayMin))
                .andExpect(jsonPath("$.data.monthly_benefit_krw").value((long) act.getMonthlyKrw() + day.getMonthlyKrw()))
                .andExpect(jsonPath("$.data.benefits[1].unit_price_status").value("estimated"))
                .andExpect(jsonPath("$.warnings[0].code").value("PRICE_ESTIMATED"));
    }

    @Test
    void 단가가_없는_발달재활은_줄어드는_시간이_null() throws Exception {
        preview("""
                {"benefits":[{"type":"dev_rehab","tier":"ga"}],"ratios":[20]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows[0].budget_krw").isNumber())
                .andExpect(jsonPath("$.data.rows[0].care_minutes_lost").value(nullValue()))
                .andExpect(jsonPath("$.data.rows[0].by_benefit[0].care_minutes_lost").value(nullValue()))
                .andExpect(jsonPath("$.data.hourly_rate_krw").value(nullValue()));
    }

    @Test
    void 비율_12는_RATIO_OUT_OF_RANGE() throws Exception {
        preview("""
                {"benefits":[{"type":"activity_support","tier":8}],"ratios":[10,12]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("RATIO_OUT_OF_RANGE"))
                .andExpect(jsonPath("$.error.field").value("ratios[1]"));
    }

    @Test
    void 없는_구간은_NOT_FOUND() throws Exception {
        preview("""
                {"benefits":[{"type":"activity_support","tier":99}],"ratios":[10]}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.field").value("benefits[0].tier"));
    }

    @Test
    void 없는_바우처는_NOT_FOUND() throws Exception {
        preview("""
                {"benefits":[{"type":"no_such_voucher","tier":"1"}],"ratios":[10]}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.field").value("benefits[0].type"));
    }

    @Test
    void benefits_나_ratios_가_비면_INVALID_INPUT() throws Exception {
        preview("""
                {"benefits":[],"ratios":[10]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.field").value("benefits"));
        preview("""
                {"benefits":[{"type":"activity_support","tier":8}],"ratios":[]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.field").value("ratios"));
    }
}
