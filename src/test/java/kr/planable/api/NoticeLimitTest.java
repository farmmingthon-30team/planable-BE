package kr.planable.api;

import kr.planable.api.budget.BudgetCalculator;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 보건복지부고시 제2025-226호: 확장형 월 한도액(제2장 제2호 가목) · 가족 활동지원사 50% 감산(제3호 다목).
 * 기대값은 이슈 #15 에 원문에서 옮겨 적은 값이다(8구간 전환 10%).
 */
@SpringBootTest
@AutoConfigureMockMvc
class NoticeLimitTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    EngineClient engine;

    static final JsonMapper JSON = JsonMapper.builder().build();

    static final String ACT = "{\"type\":\"activity_support\",\"tier\":8,\"ratio\":10%s}";
    static final String DAY_EXT = "{\"type\":\"day_activity\",\"tier\":\"extended\",\"ratio\":10}";
    static final String FAMILY = ",\"family_caregiver\":true";

    private ResultActions preview(String benefits) throws Exception {
        return mockMvc.perform(post("/api/budget/preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"benefits\":[" + benefits + "],\"ratios\":[10]}"));
    }

    /** /budget/preview 에서 활동지원 몫만. */
    private long activityPart(String benefits) throws Exception {
        JsonNode d = JSON.readTree(preview(benefits).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode part : d.path("data").path("rows").get(0).path("by_benefit")) {
            if (part.path("type").asText().equals("activity_support")) {
                return part.path("budget_krw").asLong();
            }
        }
        throw new AssertionError("활동지원 몫이 없다");
    }

    @Test
    void 네_가지_조합의_전환액이_고시_값과_맞다() throws Exception {
        assertThat(activityPart(ACT.formatted(""))).isEqualTo(466_500);                         // 보통
        assertThat(activityPart(ACT.formatted(FAMILY))).isEqualTo(233_250);                     // 가족
        assertThat(activityPart(ACT.formatted("") + "," + DAY_EXT)).isEqualTo(428_600);         // 확장형
        assertThat(activityPart(ACT.formatted(FAMILY) + "," + DAY_EXT)).isEqualTo(214_300);     // 확장형 + 가족(확장형 먼저)

        preview(ACT.formatted(FAMILY) + "," + DAY_EXT)
                .andExpect(jsonPath("$.data.benefits[0].monthly_benefit_krw").value(2_143_000))
                .andExpect(jsonPath("$.data.benefits[0].base_monthly_krw").value(4_665_000))
                .andExpect(jsonPath("$.data.benefits[0].adjustments", contains("day_activity_extended", "family_caregiver")));
    }

    @Test
    void 구간을_모르는_42만_원_예시로는_계산하지_않는다() throws Exception {
        preview("{\"type\":\"activity_support\",\"tier\":\"default\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.field").value("benefits[0].tier"))
                .andExpect(jsonPath("$.error.message").value("활동지원 구간을 확인해 주세요"));
        String in = planInput("{\"type\":\"activity_support\",\"tier\":\"default\",\"ratio\":10}");
        mockMvc.perform(post("/api/plans/options").contentType(MediaType.APPLICATION_JSON).content("{\"input\":" + in + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.field").value("benefits[0].tier"));
        mockMvc.perform(post("/api/simulate/ratios").contentType(MediaType.APPLICATION_JSON).content("{\"input\":" + in + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.field").value("benefits[0].tier"));
    }

    @Test
    void 가족_활동지원사_표시는_활동지원에만_쓴다() throws Exception {
        preview(ACT.formatted("") + ",{\"type\":\"day_activity\",\"tier\":\"basic\",\"ratio\":10,\"family_caregiver\":true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.field").value("benefits[1].family_caregiver"));
    }

    @Test
    void 세_엔드포인트의_전환액과_돌봄_감소가_서로_같다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fakeEngine(inv.getArgument(0)));
        for (String benefits : List.of(ACT.formatted(FAMILY), ACT.formatted(FAMILY) + "," + DAY_EXT, ACT.formatted("") + "," + DAY_EXT)) {
            JsonNode pv = JSON.readTree(preview(benefits).andReturn().getResponse().getContentAsString()).path("data").path("rows").get(0);
            String in = planInput(benefits);
            JsonNode opt = JSON.readTree(mockMvc.perform(post("/api/plans/options").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"input\":" + in + "}")).andReturn().getResponse().getContentAsString()).path("data").path("options").get(0);
            JsonNode sim = JSON.readTree(mockMvc.perform(post("/api/simulate/ratios").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"input\":" + in + ",\"ratios\":[10]}")).andReturn().getResponse().getContentAsString()).path("data").path("rows").get(0);

            assertThat(opt.path("budget_krw").asLong()).as(benefits).isEqualTo(pv.path("budget_krw").asLong());
            assertThat(sim.path("budget_krw").asLong()).as(benefits).isEqualTo(pv.path("budget_krw").asLong());
            // 돌봄 감소는 활동지원 몫만 센다(preview 의 by_benefit 활동지원 값)
            long actMinutes = 0;
            for (JsonNode part : pv.path("by_benefit")) {
                if (part.path("type").asText().equals("activity_support")) {
                    actMinutes = part.path("care_minutes_lost").asLong();
                }
            }
            assertThat(opt.path("care_minutes_lost").asLong()).as(benefits).isEqualTo(actMinutes);
            assertThat(sim.path("care_minutes_lost").asLong()).as(benefits).isEqualTo(actMinutes);
        }
        // 가족이면 돌봄 감소도 절반 한도액 기준
        JsonNode fam = JSON.readTree(preview(ACT.formatted(FAMILY)).andReturn().getResponse().getContentAsString());
        assertThat(fam.path("data").path("rows").get(0).path("care_minutes_lost").asLong())
                .isEqualTo(BudgetCalculator.careMinutesLost(2_332_500, 10, 17_270));
    }

    private static String planInput(String benefits) {
        return """
                {"profile":{"age_group":"youth","sido":"충북","sigungu":"청주시"},"benefits":[%s],
                 "needs":[{"id":"n1","domain":"work","item":"job_training","confirmed":true}],"priority":["work"]}
                """.formatted(benefits);
    }

    private static Map<String, Object> fakeEngine(Map<String, Object> req) {
        EngineDtos.Case c = (EngineDtos.Case) req.get("case");
        Map<String, Object> gates = new LinkedHashMap<>();
        c.items().forEach(i -> gates.put(i.key(), "allow"));
        List<Map<String, Object>> its = new ArrayList<>();
        c.items().stream().filter(i -> i.key().equals("job_training")).forEach(i ->
                its.add(Map.of("id", i.key(), "nominal_won", i.price(), "upper_won", i.upperPrice(), "units", i.units(), "one_time", i.oneTime())));
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("items", its);
        plan.put("budgeted_won", its.stream().mapToInt(m -> (Integer) m.get("nominal_won")).sum());
        plan.put("remaining_convertible_won", 0);
        plan.put("care_lost_minutes", 1);
        plan.put("goal_coverage", Map.of("a", 1.0));
        plan.put("status", "draft");
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", "ok");
        res.put("item_gates", gates);
        res.put("plans", Map.of("균형", plan));
        return res;
    }
}
