package kr.planable.api;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.plan.EngineClient;
import kr.planable.api.plan.EngineDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 엔진은 가짜(EngineClient 목)로 끼운다. */
@SpringBootTest
@AutoConfigureMockMvc
class SimulateRatiosTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    EngineClient engine;

    /** 청주시 8구간 청년. 지금 비율 10%. 욕구 2개(마음 상담·직업훈련). */
    static final String INPUT = """
            {"profile":{"age_group":"youth","sido":"충북","sigungu":"청주시"},
             "benefits":[{"type":"activity_support","tier":8,"ratio":10}],
             "needs":[
               {"id":"n1","domain":"mental_health","item":"counseling","label":"마음 상담","confirmed":true},
               {"id":"n2","domain":"work","item":"job_training","label":"직업훈련","confirmed":true}],
             "priority":["work","mental_health"],
             "constraints":{__CONS__}}
            """;

    private static String body(String constraints, String extra) {
        return "{\"input\":" + INPUT.replace("__CONS__", constraints) + extra + "}";
    }

    private ResultActions call(String body) throws Exception {
        return mockMvc.perform(post("/api/simulate/ratios").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** '균형'에 wanted 중 고른 품목을 넣는 가짜 engine.recommend() 응답. */
    private static Map<String, Object> fake(Map<String, Object> req, Set<String> wanted, Predicate<EngineDtos.Case> all) {
        EngineDtos.Case c = (EngineDtos.Case) req.get("case");
        Map<String, Object> gates = new LinkedHashMap<>();
        c.items().forEach(i -> gates.put(i.key(), "allow"));
        List<EngineDtos.Item> picked = c.items().stream().filter(i -> wanted.contains(i.key())).toList();
        List<EngineDtos.Item> chosen = all.test(c) ? picked : picked.subList(0, 1);
        List<Map<String, Object>> its = new ArrayList<>();
        for (EngineDtos.Item i : chosen) {
            its.add(Map.of("id", i.key(), "nominal_won", i.price(), "upper_won", i.upperPrice(), "units", i.units(), "one_time", i.oneTime()));
        }
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("items", its);
        plan.put("budgeted_won", chosen.stream().mapToInt(EngineDtos.Item::price).sum());
        plan.put("remaining_convertible_won", 0);
        plan.put("care_lost_minutes", 1);
        plan.put("goal_coverage", Map.of("a", chosen.size() == picked.size() ? 1.0 : 0.5));
        plan.put("status", "draft");
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", "ok");
        res.put("item_gates", gates);
        res.put("plans", Map.of("균형", plan));
        return res;
    }

    private static final Set<String> NEED_ITEMS = Set.of("counseling", "job_training");

    @Test
    void 네_행이_다_나오고_0_행은_미참여_대안이다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fake(inv.getArgument(0), NEED_ITEMS, c -> true));

        call(body("", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.option_kind").value("balanced"))
                .andExpect(jsonPath("$.data.rows[*].ratio", contains(0, 10, 15, 20)))
                .andExpect(jsonPath("$.data.rows[0].is_application_ratio").value(false))
                .andExpect(jsonPath("$.data.rows[0].budget_krw").value(0))
                .andExpect(jsonPath("$.data.rows[0].care_minutes_lost").value(0))
                .andExpect(jsonPath("$.data.rows[0].fill_rate").value(0.0))
                .andExpect(jsonPath("$.data.rows[1].is_application_ratio").value(true))
                .andExpect(jsonPath("$.data.rows[1].current").value(true))
                .andExpect(jsonPath("$.data.rows[2].current").value(false))
                .andExpect(jsonPath("$.data.rows[1].recommended").value(true))
                .andExpect(jsonPath("$.data.rows[1].budget_krw").value(BudgetCalculator.budgetKrw(4665000, 10)))
                .andExpect(jsonPath("$.data.rows[1].care_minutes_lost").value(BudgetCalculator.careMinutesLost(4665000, 10, 17270)))
                .andExpect(jsonPath("$.data.rows[3].care_minutes_lost").value(BudgetCalculator.careMinutesLost(4665000, 20, 17270)))
                .andExpect(jsonPath("$.data.rows[*].feasible", everyItem(is(true))));
        // 0 행은 엔진을 부르지 않는다. 10·15·20 세 번.
        verify(engine, times(3)).solve(any(), any());
    }

    @Test
    void 필수_돌봄을_깨는_비율은_빼지_않고_부족한_분과_함께_돌려준다() throws Exception {
        long total = BudgetCalculator.totalCareMinutes(4665000, 17270);
        long minCare = total - 1000; // 여유 1,000분
        call(body("\"min_care_minutes\":" + minCare, ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows", hasSize(4)))
                .andExpect(jsonPath("$.data.rows[0].feasible").value(true))
                .andExpect(jsonPath("$.data.rows[0].recommended").value(true))
                .andExpect(jsonPath("$.data.rows[1].feasible").value(false))
                .andExpect(jsonPath("$.data.rows[1].shortage_minutes").value(BudgetCalculator.careMinutesLost(4665000, 10, 17270) - 1000))
                .andExpect(jsonPath("$.data.rows[3].shortage_minutes").value(BudgetCalculator.careMinutesLost(4665000, 20, 17270) - 1000))
                .andExpect(jsonPath("$.data.rows[1].reason", containsString("모자라요")))
                .andExpect(jsonPath("$.data.rows[1].fill_rate").value(nullValue()))
                .andExpect(jsonPath("$.data.insight.code").value("CARE_LIMIT"))
                .andExpect(jsonPath("$.data.insight.text", startsWith("10%부터는")));
        verify(engine, times(0)).solve(any(), any());
    }

    @Test
    void 비율이_null_이고_어느_비율도_필수_돌봄을_못_지켜도_200_이고_0_행이_추천이다() throws Exception {
        long minCare = BudgetCalculator.totalCareMinutes(4665000, 17270) - 1000;
        String in = body("\"min_care_minutes\":" + minCare, ",\"option_kind\":\"balanced\",\"ratios\":[0,10,15,20]")
                .replace("\"tier\":8,\"ratio\":10", "\"tier\":8,\"ratio\":null");
        call(in)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.rows[?(@.is_application_ratio == true)].feasible", everyItem(is(false))))
                .andExpect(jsonPath("$.data.rows[0].ratio").value(0))
                .andExpect(jsonPath("$.data.rows[0].recommended").value(true))
                .andExpect(jsonPath("$.data.rows[*].current", everyItem(is(false))));
        verify(engine, times(0)).solve(any(), any());
    }

    @Test
    void 비율이_null_이어도_계산한다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fake(inv.getArgument(0), NEED_ITEMS, c -> true));
        call(body("", "").replace("\"tier\":8,\"ratio\":10", "\"tier\":8,\"ratio\":null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows", hasSize(4)))
                .andExpect(jsonPath("$.data.rows[*].current", everyItem(is(false))));
    }

    @Test
    void 비율을_올려도_채움이_같으면_SAME_FILL_MORE_LOSS() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fake(inv.getArgument(0), NEED_ITEMS, c -> true));
        long more = BudgetCalculator.careMinutesLost(4665000, 20, 17270) - BudgetCalculator.careMinutesLost(4665000, 10, 17270);

        call(body("", ""))
                .andExpect(jsonPath("$.data.insight.code").value("SAME_FILL_MORE_LOSS"))
                .andExpect(jsonPath("$.data.insight.text").value(
                        "10%에서 20%로 더 옮겨도 채워지는 정도는 같고, 활동지원 시간만 " + BudgetCalculator.durationText(more) + " 더 줄어요"));
    }

    @Test
    void 더_옮겨야_채워지면_MORE_FILL_과_추천_비율() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv ->
                fake(inv.getArgument(0), NEED_ITEMS, c -> c.vouchers().get(0).maxBps() >= 1500));

        call(body("", ""))
                .andExpect(jsonPath("$.data.rows[2].recommended").value(true))
                .andExpect(jsonPath("$.data.rows[1].recommended").value(false))
                .andExpect(jsonPath("$.data.insight.code").value("MORE_FILL"))
                .andExpect(jsonPath("$.data.insight.text").value("15%까지 옮기면 '직업훈련'까지 채울 수 있어요. 그보다 더 옮겨도 더 채워지지 않아요"));
    }

    @Test
    void 육개월_전개는_이월하고_일회성_물품은_첫_달에만_든다() throws Exception {
        // 주거용품(한 번 사는 물품) + 직업훈련(매달)
        String in = body("", "").replace("\"item\":\"counseling\",\"label\":\"마음 상담\"", "\"item\":\"housing_goods\",\"label\":\"주거용품\"")
                .replace("\"domain\":\"mental_health\"", "\"domain\":\"housing\"");
        given(engine.solve(any(), any())).willAnswer(inv -> fake(inv.getArgument(0), Set.of("housing_goods", "job_training"), c -> true));

        String json = call(in).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode six = JsonMapper.builder().build().readTree(json).path("data").path("six_months");
        assertThat(six.path("ratio").asInt()).isEqualTo(10);
        JsonNode months = six.path("months");
        assertThat(months.size()).isEqualTo(6);
        long transfer = BudgetCalculator.budgetKrw(4665000, 10);
        long first = months.get(0).path("expense_krw").asLong();
        long later = months.get(1).path("expense_krw").asLong();
        assertThat(first).isGreaterThan(later);                       // 첫 달에만 물품 값
        for (int t = 1; t < 6; t++) {
            assertThat(months.get(t).path("expense_krw").asLong()).isEqualTo(later);
        }
        long carry = 0;
        for (JsonNode m : months) {                                    // 이월 식 그대로
            long available = transfer + carry;
            long covered = Math.min(m.path("expense_krw").asLong(), available);
            assertThat(m.path("transfer_krw").asLong()).isEqualTo(transfer);
            assertThat(m.path("available_krw").asLong()).isEqualTo(available);
            assertThat(m.path("covered_krw").asLong()).isEqualTo(covered);
            carry = available - covered;
            assertThat(m.path("carryover_krw").asLong()).isEqualTo(carry);
        }
        assertThat(six.path("transfer_total_krw").asLong()).isEqualTo(transfer * 6);
        assertThat(six.path("carryover_end_krw").asLong()).isEqualTo(carry);
        assertThat(six.path("assumptions").toString()).contains("SAME_MONTHLY_TRANSFER");
    }

    @Test
    void 비율_12_는_RATIO_OUT_OF_RANGE_없는_option_kind_는_NOT_FOUND() throws Exception {
        call(body("", ",\"ratios\":[0,12]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RATIO_OUT_OF_RANGE"))
                .andExpect(jsonPath("$.error.field").value("ratios[1]"));
        call(body("", ",\"ratios\":[5]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RATIO_OUT_OF_RANGE"));
        call(body("", ",\"option_kind\":\"local_first\""))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.field").value("option_kind"));
    }

    @Test
    void 확인한_욕구가_0개면_INVALID_INPUT_엔진_시간_초과는_ENGINE_TIMEOUT() throws Exception {
        call(body("", "").replace("\"confirmed\":true", "\"confirmed\":false"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.field").value("needs"));

        given(engine.solve(any(), any())).willThrow(new ApiException(ErrorCode.ENGINE_TIMEOUT));
        call(body("", ""))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.error.code").value("ENGINE_TIMEOUT"));
    }
}
