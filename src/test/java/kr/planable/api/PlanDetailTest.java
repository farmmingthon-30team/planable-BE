package kr.planable.api;

import kr.planable.api.plan.EngineClient;
import kr.planable.api.plan.EngineDtos;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 엔진은 가짜로, 자원은 V6 로 적재된 실제 DB 자료로 본다. */
@SpringBootTest
@AutoConfigureMockMvc
class PlanDetailTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    EngineClient engine;

    @Value("${app.detail.resources-per-item}")
    int perItem;

    static final JsonMapper JSON = JsonMapper.builder().build();

    static String input(String sido, String sigungu, String needs) {
        return """
                {"profile":{"age_group":"youth","disability_types":["physical"],"sido":"%s","sigungu":"%s"},
                 "benefits":[{"type":"activity_support","tier":8,"ratio":null}],
                 "needs":[%s],"priority":[]}
                """.formatted(sido, sigungu, needs);
    }

    static final String COUNSEL_JOB = """
            {"id":"n1","domain":"mental_health","item":"counseling","label":"마음 상담","confirmed":true},
            {"id":"n2","domain":"work","item":"job_training","label":"직업훈련","confirmed":true}""";
    /** 주거용품은 한 번 사는 물품(services.kind='purchase'). */
    static final String HOUSING_JOB = """
            {"id":"h1","domain":"housing","item":"housing_goods","label":"주거용품","confirmed":true},
            {"id":"n2","domain":"work","item":"job_training","label":"직업훈련","confirmed":true}""";
    /** 생활용품은 V7 에서 매달 드는 비용으로 고쳤다(단가 단위 '월'). 매장이라 자원 자료는 없다. */
    static final String GOODS_JOB = """
            {"id":"g1","domain":"daily_living","item":"daily_goods","label":"생활용품","confirmed":true},
            {"id":"n2","domain":"work","item":"job_training","label":"직업훈련","confirmed":true}""";

    /** '균형'에 욕구 품목을 다 넣는 가짜 engine.recommend() 응답. */
    private void fakeEngine(Set<String> wanted) {
        given(engine.solve(any(), any())).willAnswer(inv -> {
            EngineDtos.Case c = (EngineDtos.Case) ((Map<?, ?>) inv.getArgument(0)).get("case");
            Map<String, Object> gates = new LinkedHashMap<>();
            c.items().forEach(i -> gates.put(i.key(), "allow"));
            List<Map<String, Object>> its = new ArrayList<>();
            c.items().stream().filter(i -> wanted.contains(i.key())).forEach(i ->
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
        });
    }

    private ResultActions detail(String input, String kind) throws Exception {
        return mockMvc.perform(post("/api/plans/detail").contentType(MediaType.APPLICATION_JSON)
                .content("{\"input\":" + input + (kind == null ? "" : ",\"option_kind\":\"" + kind + "\"") + "}"));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void 청주_상담_직업훈련은_품목마다_자원이_붙고_청주_것이_먼저다() throws Exception {
        fakeEngine(Set.of("counseling", "job_training"));
        JsonNode body = json(detail(input("충북", "청주시", COUNSEL_JOB), "balanced").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.option_kind").value("balanced"))
                .andExpect(jsonPath("$.data.items[*].service", contains("counseling", "job_training")))
                .andExpect(jsonPath("$.data.items[*].not_found", everyItem(is(false))))
                .andExpect(jsonPath("$.data.items[0].why[0].code").value("need_covered"))
                .andExpect(jsonPath("$.data.items[0].why[0].need_id").value("n1"))
                .andExpect(jsonPath("$.data.items[0].assumption", containsString("가정 금액")))
                .andExpect(jsonPath("$.data.items[0].frequency").value("월 2회")));
        for (JsonNode it : body.path("data").path("items")) {
            JsonNode res = it.path("resources");
            assertThat(res.size()).isLessThanOrEqualTo(perItem);              // 품목당 자원 수 제한
            assertThat(it.path("more_resources").asInt()).isGreaterThan(0);
            assertThat(res.get(0).path("scope").asText()).isEqualTo("same_sigungu");
            assertThat(res.get(0).path("sigungu").asText()).isEqualTo("청주시");
            for (JsonNode r : res) {
                assertThat(r.path("price_text").asText()).isNotBlank();
                assertThat(r.path("source").path("title").asText()).isNotBlank();
                assertThat(r.path("details").has("item_map")).isFalse();     // 내부 키는 내보내지 않는다
            }
        }
    }

    @Test
    void 금액_합이_plans_options_의_같은_안과_같다() throws Exception {
        fakeEngine(Set.of("housing_goods", "job_training"));
        String in = input("충북", "청주시", HOUSING_JOB);
        JsonNode opt = JSON.readTree(mockMvc.perform(post("/api/plans/options").contentType(MediaType.APPLICATION_JSON)
                .content("{\"input\":" + in + "}")).andReturn().getResponse().getContentAsString()).path("data").path("options").get(0);
        JsonNode d = json(detail(in, "balanced").andExpect(status().isOk())).path("data");

        for (String f : List.of("budget_krw", "monthly_cost_krw", "one_time_cost_krw", "remaining_krw")) {
            assertThat(d.path(f).asLong()).as(f).isEqualTo(opt.path(f).asLong());
        }
        long monthly = 0, once = 0;
        for (JsonNode it : d.path("items")) {
            monthly += it.path("monthly_krw").asLong();
            once += it.path("one_time_krw").asLong();
        }
        assertThat(monthly).isEqualTo(d.path("monthly_cost_krw").asLong());
        assertThat(once).isEqualTo(d.path("one_time_cost_krw").asLong());
        assertThat(once).isGreaterThan(0);                                     // 주거용품은 한 번 사는 물품
        assertThat(monthly).isGreaterThan(0);                                  // 직업훈련은 매달
    }

    @Test
    void 매장_품목은_자원이_없으면_not_found_이고_지어내지_않는다() throws Exception {
        fakeEngine(Set.of("daily_goods", "job_training"));
        detail(input("충북", "청주시", GOODS_JOB), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].service").value("daily_goods"))
                .andExpect(jsonPath("$.data.items[0].not_found").value(true))
                .andExpect(jsonPath("$.data.items[0].resources", hasSize(0)))
                .andExpect(jsonPath("$.data.items[0].more_resources").value(0))
                .andExpect(jsonPath("$.data.items[0].one_time_krw").value(0))   // V7: 매달 드는 비용
                .andExpect(jsonPath("$.data.items[0].monthly_krw").value(greaterThan(0)))
                .andExpect(jsonPath("$.data.items[0].frequency").value("매달"));
    }

    @Test
    void 비시범지역_수성구도_자원이_나오고_같은_시도를_가까운_순으로_찾는다() throws Exception {
        fakeEngine(Set.of("counseling", "job_training"));
        JsonNode items = json(detail(input("대구", "수성구", COUNSEL_JOB), "balanced").andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[*].code", hasItem("NOT_PILOT_REGION")))).path("data").path("items");
        JsonNode counsel = items.get(0).path("resources");
        assertThat(counsel.size()).isGreaterThan(0);
        List<Double> nearby = new ArrayList<>();
        int lastRank = -1;
        for (JsonNode r : counsel) {
            int rank = switch (r.path("scope").asText()) {
                case "same_sigungu" -> 0;
                case "same_sido_wide" -> 1;
                default -> 2;
            };
            assertThat(rank).isGreaterThanOrEqualTo(lastRank);                 // 사는 곳 → 시도 전체 → 같은 시도
            lastRank = rank;
            if (rank == 2) {
                nearby.add(r.path("distance_km").asDouble());
            }
        }
        assertThat(nearby).isNotEmpty();
        assertThat(nearby).isSorted();
    }

    @Test
    void 없는_option_kind_는_NOT_FOUND() throws Exception {
        fakeEngine(Set.of("counseling", "job_training"));
        detail(input("충북", "청주시", COUNSEL_JOB), "local_first")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.field").value("option_kind"));
        // 종류는 맞지만 이 입력에서 엔진이 내지 않은 안
        detail(input("충북", "청주시", COUNSEL_JOB), "save_cost")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.field").value("option_kind"));
    }

    @Test
    void 전환하지_않는_안은_품목이_없고_금액이_0() throws Exception {
        fakeEngine(Set.of("counseling", "job_training"));
        detail(input("충북", "청주시", COUNSEL_JOB), "keep_current")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ratio").value(nullValue()))
                .andExpect(jsonPath("$.data.budget_krw").value(0))
                .andExpect(jsonPath("$.data.items", hasSize(0)));
    }
}
