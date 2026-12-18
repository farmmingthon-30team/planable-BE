package kr.planable.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class MetaBenefitTiersTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void benefit_tiers_는_DB_값으로_구간과_기본예산을_준다() throws Exception {
        mockMvc.perform(get("/api/meta/benefit-tiers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.benefits[0].type").value("activity_support"))
                .andExpect(jsonPath("$.data.benefits[0].unit_price_krw").value(17270))
                .andExpect(jsonPath("$.data.benefits[0].allowed_ratios", contains(10, 15, 20)))
                .andExpect(jsonPath("$.data.benefits[0].tiers", hasSize(15)))
                .andExpect(jsonPath("$.data.benefits[0].tiers[0].tier_key").value("1"))
                .andExpect(jsonPath("$.data.benefits[0].tiers[14].tier_key").value("15"))
                .andExpect(jsonPath("$.data.benefits[0].tiers[*].tier_key", not(hasItem("default"))))
                .andExpect(jsonPath("$.data.benefits[0].unit_price_status").value("confirmed"))
                .andExpect(jsonPath("$.data.benefits[?(@.type == 'day_activity')].unit_price_status", contains("estimated")))
                .andExpect(jsonPath("$.data.benefits[?(@.type == 'after_school')].unit_price_status", contains("estimated")))
                .andExpect(jsonPath("$.data.benefits[?(@.type == 'day_activity')].unit_price_krw", contains(17270)))
                .andExpect(jsonPath("$.data.benefits[?(@.type == 'after_school')].unit_price_krw", contains(17270)))
                .andExpect(jsonPath("$.data.benefits[?(@.type == 'dev_rehab')].unit_price_status", contains("unknown")))
                .andExpect(jsonPath("$.data.default_monthly_budget_krw").value(420000))
                .andExpect(jsonPath("$.data.ratio_change_note").value("옮길 비율은 1년에 한 번만 바꿀 수 있어요"));
    }
}
