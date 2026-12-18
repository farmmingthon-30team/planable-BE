package kr.planable.api;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.common.ApiException;
import kr.planable.api.common.ErrorCode;
import kr.planable.api.meta.BenefitTierRepository;
import kr.planable.api.plan.EngineClient;
import kr.planable.api.plan.EngineDtos;
import kr.planable.api.plan.HttpEngineClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 엔진은 가짜(EngineClient 목)로 끼운다. 실제 파이썬 프로세스에 매달리지 않는다. */
@SpringBootTest
@AutoConfigureMockMvc
class PlanOptionsTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    BenefitTierRepository tierRepository;

    @Value("${app.data-version}")
    String dataVersion;

    @MockitoBean
    EngineClient engine;

    /** 청주시에 사는 청년, 확인한 욕구 2개(마음 상담·직업훈련), 비율은 엔진이 고르게 둔다. */
    static final String YOUTH_CHEONGJU = """
            {"input":{
              "profile":{"age_group":"youth","disability_types":["physical"],"severity":"severe","sido":"충북","sigungu":"청주시"},
              "benefits":[{"type":"activity_support","tier":8,"ratio":null}],
              "needs":[
                {"id":"n1","domain":"mental_health","item":"counseling","label":"마음이 힘들어요","kind":"goal","evidence":"","confirmed":true},
                {"id":"n2","domain":"work","item":"job_training","label":"일하고 싶어요","kind":"goal","evidence":"","confirmed":true},
                {"id":"n3","domain":"leisure","item":"leisure","label":"아직 확인 안 함","kind":"goal","evidence":"","confirmed":false}
              ],
              "priority":["work","mental_health"],
              "mobility_difficulty":false,
              "constraints":{},
              "locks":{"fixed":[],"excluded":[]},
              "entered_by":"self"}}
            """;

    private ResultActions call(String body) throws Exception {
        return mockMvc.perform(post("/api/plans/options").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static EngineDtos.Case caseOf(Map<String, Object> req) {
        return (EngineDtos.Case) req.get("case");
    }

    /**
     * engine.recommend() 모양을 흉내 내는 가짜 응답. budget 안에 드는 need 품목을 '균형'에 넣고,
     * 첫 품목만 '지출 절약', 빈 조합을 '현재 유지(비교용)'로 낸다.
     */
    private static Map<String, Object> fakeEngine(Map<String, Object> req, Predicate<EngineDtos.Case> canAffordAll) {
        EngineDtos.Case c = caseOf(req);
        Map<String, Object> gates = new LinkedHashMap<>();
        c.items().forEach(i -> gates.put(i.key(), "allow"));
        List<EngineDtos.Item> wanted = c.items().stream()
                .filter(i -> Set.of("counseling", "job_training").contains(i.key())).toList();
        List<EngineDtos.Item> chosen = canAffordAll.test(c) ? wanted : wanted.subList(0, 1);
        Map<String, Object> plans = new LinkedHashMap<>();
        plans.put("균형", plan(chosen, 900));
        plans.put("지출 절약", plan(wanted.subList(0, 1), 400));
        plans.put("현재 유지(비교용)", plan(List.of(), 0));
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", "ok");
        res.put("item_gates", gates);
        res.put("policy_version", "test");
        res.put("plans", plans);
        return res;
    }

    private static Map<String, Object> plan(List<EngineDtos.Item> items, int lost) {
        List<Map<String, Object>> its = new ArrayList<>();
        for (EngineDtos.Item i : items) {
            its.add(Map.of("id", i.key(), "nominal_won", i.price(), "upper_won", i.upperPrice(), "units", i.units(), "one_time", i.oneTime()));
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("items", its);
        p.put("budgeted_won", items.stream().mapToInt(EngineDtos.Item::price).sum());
        p.put("care_lost_minutes", lost);
        p.put("goal_coverage", Map.of("사회참여", items.isEmpty() ? 0.0 : 1.0, "학습·일", items.size() > 1 ? 1.0 : 0.0));
        p.put("status", "draft");
        return p;
    }

    private long budgetAt(int ratio) {
        short year = Short.parseShort(dataVersion.substring(0, 4));
        int monthly = tierRepository.findByBenefitCodeAndTierKeyAndValidYear("activity_support", "8", year).orElseThrow().getMonthlyKrw();
        return BudgetCalculator.budgetKrw(monthly, ratio);
    }

    @Test
    void 청주_청년_욕구_2개면_선택지가_1에서_3개_나오고_가장_작은_비율을_고른다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fakeEngine(inv.getArgument(0), c -> true));

        call(YOUTH_CHEONGJU)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("ok"))
                .andExpect(jsonPath("$.data.recommended_ratio").value(10))
                .andExpect(jsonPath("$.data.options", hasSize(allOf(greaterThanOrEqualTo(1), lessThanOrEqualTo(3)))))
                .andExpect(jsonPath("$.data.options[0].kind").value("balanced"))
                .andExpect(jsonPath("$.data.options[0].title").value("균형"))
                .andExpect(jsonPath("$.data.options[0].recommended").value(true))
                .andExpect(jsonPath("$.data.options[0].ratio").value(10))
                .andExpect(jsonPath("$.data.options[0].budget_krw").value(budgetAt(10)))
                .andExpect(jsonPath("$.data.options[0].coverage.covered").value(2))
                .andExpect(jsonPath("$.data.options[0].coverage.total").value(2))
                // 엔진 값(900)이 아니라 전환액 기준: /budget/preview 와 같은 1,621분
                .andExpect(jsonPath("$.data.options[0].care_minutes_lost").value(BudgetCalculator.careMinutesLost(4665000, 10, 17270)))
                .andExpect(jsonPath("$.data.options[1].care_minutes_lost").value(BudgetCalculator.careMinutesLost(4665000, 10, 17270)))
                .andExpect(jsonPath("$.data.options[0].items[*].service", containsInAnyOrder("counseling", "job_training")))
                .andExpect(jsonPath("$.data.options[0].uses_other_programs").value(false))
                .andExpect(jsonPath("$.data.options[0].hard_filter.passed").value(true))
                .andExpect(jsonPath("$.data.options[1].kind").value("save_cost"))
                .andExpect(jsonPath("$.data.options[1].recommended").value(false))
                .andExpect(jsonPath("$.data.options[2].kind").value("keep_current"))
                .andExpect(jsonPath("$.data.options[2].ratio").value(nullValue()))
                .andExpect(jsonPath("$.data.options[2].budget_krw").value(0))
                .andExpect(jsonPath("$.data.options[2].care_minutes_lost").value(0))
                .andExpect(jsonPath("$.data.options[2].recommended").value(false))
                .andExpect(jsonPath("$.data.is_pilot").value(true))
                .andExpect(jsonPath("$.data.is_simulation").value(false))
                .andExpect(jsonPath("$.data.uncovered_reasons", hasSize(0)))
                .andExpect(jsonPath("$.warnings[*].code", contains("PRICE_ESTIMATED")));

        // 비율 10 에서 다 채웠으므로 엔진은 한 번만 불린다.
        verify(engine, times(1)).solve(any(), any());
    }

    @Test
    void 엔진에_보내는_Case_는_DB_값과_엔진_단위를_따른다() throws Exception {
        List<Map<String, Object>> seen = new ArrayList<>();
        given(engine.solve(any(), any())).willAnswer(inv -> {
            seen.add(inv.getArgument(0));
            return fakeEngine(inv.getArgument(0), c -> true);
        });
        call(YOUTH_CHEONGJU).andExpect(status().isOk());

        EngineDtos.Case c = caseOf(seen.get(0));
        assertThat(c.age()).isEqualTo(28);                         // youth 대표 나이(가정값)
        assertThat(c.region()).isEqualTo("43110");
        assertThat(c.careRate()).isEqualTo(17270);                  // 원/시간
        assertThat(c.vouchers()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo("activity");
            assertThat(v.monthlyWon()).isEqualTo(4665000);
            assertThat(v.maxBps()).isEqualTo(1000);                 // 10% = 1000bp
        });
        assertThat(c.careMinutes()).isEqualTo(BudgetCalculator.totalCareMinutes(4665000, 17270));
        assertThat(c.items()).hasSizeLessThanOrEqualTo(14);
        assertThat(c.items()).extracting(EngineDtos.Item::key).contains("counseling", "job_training", "ast_hours");
        assertThat(c.items()).extracting(EngineDtos.Item::key).doesNotContain("leisure"); // 확인 안 한 욕구
        // mental_health·work 의 engine_axis(1·2)에 목표 1.0, 나머지 0
        assertThat(c.goals()).containsExactly(0.0, 1.0, 1.0, 0.0);
        EngineDtos.Item counseling = c.items().stream().filter(i -> i.key().equals("counseling")).findFirst().orElseThrow();
        assertThat(counseling.units()).isEqualTo(2);                 // cap 12 / 6개월 = 월 2회
        assertThat(counseling.price()).isEqualTo(120000);
    }

    @Test
    void 비율이_null_이면_다_채우는_가장_작은_비율까지_올린다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv ->
                fakeEngine(inv.getArgument(0), c -> c.vouchers().get(0).maxBps() >= 2000));

        call(YOUTH_CHEONGJU)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recommended_ratio").value(20))
                .andExpect(jsonPath("$.data.options[0].ratio").value(20))
                .andExpect(jsonPath("$.data.options[0].budget_krw").value(budgetAt(20)))
                .andExpect(jsonPath("$.data.options[0].coverage.covered").value(2));
        verify(engine, times(3)).solve(any(), any());
    }

    @Test
    void 조건을_채우는_안이_없으면_200_에_hold() throws Exception {
        given(engine.solve(any(), any())).willReturn(Map.of(
                "status", "no_feasible_portfolio", "item_gates", Map.of(),
                "reasons", List.of("essential_goals_jointly_infeasible")));

        call(YOUTH_CHEONGJU)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("hold"))
                .andExpect(jsonPath("$.data.options", hasSize(1)))
                .andExpect(jsonPath("$.data.options[0].kind").value("keep_current"))
                .andExpect(jsonPath("$.data.options[0].recommended").value(false))
                .andExpect(jsonPath("$.data.uncovered_reasons", hasSize(2)))
                .andExpect(jsonPath("$.data.uncovered_reasons[0].reason").value("essential_goals_jointly_infeasible"))
                .andExpect(jsonPath("$.data.uncovered_reasons[0].text").value("꼭 필요한 목표를 한꺼번에 채울 수 없어요"))
                .andExpect(jsonPath("$.warnings[0].message").value("조건을 모두 채우는 안을 찾지 못했어요"))
                .andExpect(jsonPath("$.warnings[0].code").value("PLAN_HOLD"));
    }

    @Test
    void 확인한_욕구가_0개면_INVALID_INPUT() throws Exception {
        call(YOUTH_CHEONGJU.replace("\"confirmed\":true", "\"confirmed\":false"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.field").value("needs"));
    }

    @Test
    void 엔진_시간_초과는_ENGINE_TIMEOUT() throws Exception {
        given(engine.solve(any(), any())).willThrow(new ApiException(ErrorCode.ENGINE_TIMEOUT));

        call(YOUTH_CHEONGJU)
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("ENGINE_TIMEOUT"));
    }

    @Test
    void 엔진이_안_떠_있으면_연결_거절도_ENGINE_TIMEOUT() {
        // 실제 HTTP 클라이언트로, 아무도 듣지 않는 포트에 붙여 본다.
        HttpEngineClient client = new HttpEngineClient("http://127.0.0.1:1", Duration.ofSeconds(3), JsonMapper.builder().build());
        assertThatThrownBy(() -> client.solve(Map.of("case", Map.of()), Duration.ofSeconds(3)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.ENGINE_TIMEOUT));
    }

    @Test
    void 품목이_14개를_넘으면_엔진에는_14개만_보내고_뺀_것을_알린다() throws Exception {
        List<Map<String, Object>> seen = new ArrayList<>();
        given(engine.solve(any(), any())).willAnswer(inv -> {
            seen.add(inv.getArgument(0));
            return fakeEngine(inv.getArgument(0), c -> true);
        });
        // 품목을 지목하지 않은 욕구라야 같은 축 제한 없이 15개가 다 후보가 된다.
        String allDomains = YOUTH_CHEONGJU.replace("\"item\":\"counseling\"", "\"item\":null")
                .replace("\"item\":\"job_training\"", "\"item\":null").replace("\"priority\":[\"work\",\"mental_health\"]",
                "\"priority\":[\"work\",\"mental_health\",\"physical_health\",\"housing\",\"daily_living\",\"learning\",\"leisure\",\"mobility\"]");

        call(allDomains)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].hard_filter.blocked[?(@.reason == 'trimmed')]", hasSize(1)));
        assertThat(caseOf(seen.get(0)).items()).hasSize(14);
        verify(engine, atLeastOnce()).solve(any(), any());
    }

    @Test
    void 지목한_품목이_있는_축에서는_그_품목만_후보에_남는다() throws Exception {
        List<Map<String, Object>> seen = new ArrayList<>();
        given(engine.solve(any(), any())).willAnswer(inv -> {
            seen.add(inv.getArgument(0));
            return fakeEngine(inv.getArgument(0), c -> true);
        });
        // 우선순위에 leisure·learning 을 넣어도 상담(축1)·직업훈련(축2)이 지목됐으므로 같은 축 품목은 빠진다.
        String body = YOUTH_CHEONGJU.replace("\"priority\":[\"work\",\"mental_health\"]",
                "\"priority\":[\"work\",\"mental_health\",\"leisure\",\"learning\",\"physical_health\"]");
        call(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].hard_filter.blocked[?(@.reason == 'same_axis_as_requested')].service",
                        hasItems("leisure", "lifelong", "edu_support", "fitness", "rehab", "dev_rehab", "med_supply")));

        List<String> keys = caseOf(seen.get(0)).items().stream().map(EngineDtos.Item::key).toList();
        assertThat(keys).contains("counseling", "job_training", "ast_hours"); // 축0 은 지목이 없어 그대로
        assertThat(keys).doesNotContain("leisure", "lifelong", "edu_support", "fitness", "rehab", "dev_rehab", "med_supply");
        assertThat(caseOf(seen.get(0)).locked()).isEmpty();                // locked 로 강제하지 않는다
    }

    @Test
    void 도메인만_적은_need_의_품목은_같은_축이어도_남는다() throws Exception {
        List<Map<String, Object>> seen = new ArrayList<>();
        given(engine.solve(any(), any())).willAnswer(inv -> {
            seen.add(inv.getArgument(0));
            return fakeEngine(inv.getArgument(0), c -> true);
        });
        // need A = 마음 상담(품목 지목), need B = 몸 건강(도메인만). 둘 다 축1.
        String body = YOUTH_CHEONGJU
                .replace("{\"id\":\"n2\",\"domain\":\"work\",\"item\":\"job_training\"",
                        "{\"id\":\"n2\",\"domain\":\"physical_health\",\"item\":null")
                .replace("\"priority\":[\"work\",\"mental_health\"]", "\"priority\":[\"mental_health\",\"leisure\"]");
        call(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].hard_filter.blocked[?(@.reason == 'same_axis_as_requested')].service",
                        contains("leisure")));

        List<String> keys = caseOf(seen.get(0)).items().stream().map(EngineDtos.Item::key).toList();
        assertThat(keys).contains("counseling", "fitness", "rehab", "dev_rehab", "med_supply");
        assertThat(keys).doesNotContain("leisure");
    }

    @Test
    void 전환안_3개와_0퍼센트_안이_함께_나온다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> {
            Map<String, Object> res = fakeEngine(inv.getArgument(0), c -> true);
            @SuppressWarnings("unchecked")
            Map<String, Object> plans = (Map<String, Object>) res.get("plans");
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("균형", plans.get("균형"));
            copy.put("돌봄 유지", plans.get("지출 절약"));
            copy.put("다른 목표 조합", plans.get("지출 절약"));
            copy.put("지출 절약", plans.get("지출 절약"));
            copy.put("현재 유지(비교용)", plans.get("현재 유지(비교용)"));
            res.put("plans", copy);
            return res;
        });
        call(YOUTH_CHEONGJU)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options", hasSize(4)))
                .andExpect(jsonPath("$.data.options[*].kind", contains("balanced", "keep_care", "other_goals", "keep_current")));
    }

    @Test
    void 바우처가_여럿이면_활동지원_전환분만_돌봄_분으로_센다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fakeEngine(inv.getArgument(0), c -> true));
        String body = YOUTH_CHEONGJU.replace("\"benefits\":[{\"type\":\"activity_support\",\"tier\":8,\"ratio\":null}]",
                "\"benefits\":[{\"type\":\"activity_support\",\"tier\":8,\"ratio\":10},{\"type\":\"day_activity\",\"plan_type\":\"basic\",\"ratio\":20}]");
        call(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].care_minutes_lost").value(BudgetCalculator.careMinutesLost(4665000, 10, 17270)));
    }

    @Test
    void 엔진이_빈_조합을_전환안으로_내도_0퍼센트_안과_겹치지_않게_뺀다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> {
            Map<String, Object> res = fakeEngine(inv.getArgument(0), c -> true);
            @SuppressWarnings("unchecked")
            Map<String, Object> plans = (Map<String, Object>) res.get("plans");
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("균형", plans.get("균형"));
            copy.put("다른 목표 조합", plans.get("현재 유지(비교용)")); // 빈 조합
            res.put("plans", copy);
            return res;
        });
        call(YOUTH_CHEONGJU)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[*].kind", contains("balanced", "keep_current")));
    }

    /** tier 8 총 돌봄에서 1,000분만 여유를 두는 필수 돌봄. 10%(1,621분)도 못 옮긴다. */
    private static long tightMinimumCare() {
        return BudgetCalculator.totalCareMinutes(4665000, 17270) - 1000;
    }

    @Test
    void 어느_비율도_필수_돌봄을_못_지키면_엔진을_부르지_않고_0퍼센트를_추천한다() throws Exception {
        String body = YOUTH_CHEONGJU.replace("\"constraints\":{}", "\"constraints\":{\"min_care_minutes\":" + tightMinimumCare() + "}");
        long shortfall = BudgetCalculator.careMinutesLost(4665000, 10, 17270) - 1000;
        call(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ok"))
                .andExpect(jsonPath("$.data.recommended_ratio").value(nullValue()))
                .andExpect(jsonPath("$.data.options", hasSize(1)))
                .andExpect(jsonPath("$.data.options[0].kind").value("keep_current"))
                .andExpect(jsonPath("$.data.options[0].recommended").value(true))
                .andExpect(jsonPath("$.warnings[?(@.code == 'CARE_PROTECTED')].message",
                        contains(containsString(BudgetCalculator.durationText(shortfall) + " 모자라요"))));
        verify(engine, times(0)).solve(any(), any());
    }

    @Test
    void 명시한_비율이_필수_돌봄을_못_지켜도_에러가_아니라_0퍼센트_추천() throws Exception {
        String body = YOUTH_CHEONGJU
                .replace("\"tier\":8,\"ratio\":null", "\"tier\":8,\"ratio\":10")
                .replace("\"constraints\":{}", "\"constraints\":{\"min_care_minutes\":" + tightMinimumCare() + "}");
        call(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ok"))
                .andExpect(jsonPath("$.data.options[*].kind", contains("keep_current")))
                .andExpect(jsonPath("$.data.options[0].recommended").value(true))
                .andExpect(jsonPath("$.warnings[?(@.code == 'CARE_PROTECTED')]", hasSize(1)));
        verify(engine, times(0)).solve(any(), any());
    }

    @Test
    void 필수_돌봄_여유가_일부_비율만_허용하면_그_비율만_시도한다() throws Exception {
        List<Integer> bps = new ArrayList<>();
        given(engine.solve(any(), any())).willAnswer(inv -> {
            bps.add(caseOf(inv.getArgument(0)).vouchers().get(0).maxBps());
            return fakeEngine(inv.getArgument(0), c -> false); // 다 못 채워 끝까지 시도하게
        });
        // 여유 = 15% 감소분: 10·15 는 되고 20 은 안 된다.
        long slack = BudgetCalculator.careMinutesLost(4665000, 15, 17270);
        long minCare = BudgetCalculator.totalCareMinutes(4665000, 17270) - slack;
        call(YOUTH_CHEONGJU.replace("\"constraints\":{}", "\"constraints\":{\"min_care_minutes\":" + minCare + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.options[0].kind").value("balanced"))
                .andExpect(jsonPath("$.data.options[0].ratio").value(10));
        assertThat(bps).containsExactly(1000, 1500);
    }

    @Test
    void 비시범지역도_계산하고_모의계산이라고_알린다() throws Exception {
        given(engine.solve(any(), any())).willAnswer(inv -> fakeEngine(inv.getArgument(0), c -> true));

        call(YOUTH_CHEONGJU.replace("\"sido\":\"충북\",\"sigungu\":\"청주시\"", "\"sido\":\"대구\",\"sigungu\":\"수성구\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ok"))
                .andExpect(jsonPath("$.data.is_pilot").value(false))
                .andExpect(jsonPath("$.data.is_simulation").value(true))
                .andExpect(jsonPath("$.data.options[0].kind").value("balanced"))
                .andExpect(jsonPath("$.data.options[0].status").value("draft"))
                .andExpect(jsonPath("$.warnings[?(@.code == 'NOT_PILOT_REGION')]", hasSize(1)));
    }

    @Test
    void 필수_돌봄을_채우는_전환안이_없으면_0퍼센트_안을_추천한다() throws Exception {
        given(engine.solve(any(), any())).willReturn(Map.of(
                "status", "care_gap", "item_gates", Map.of(),
                "reasons", List.of("minimum_care_already_unmet"), "care_gap_minutes", 100));

        call(YOUTH_CHEONGJU.replace("\"constraints\":{}", "\"constraints\":{\"min_care_minutes\":999999}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ok"))
                .andExpect(jsonPath("$.data.recommended_ratio").value(nullValue()))
                .andExpect(jsonPath("$.data.options", hasSize(1)))
                .andExpect(jsonPath("$.data.options[0].kind").value("keep_current"))
                .andExpect(jsonPath("$.data.options[0].recommended").value(true))
                .andExpect(jsonPath("$.data.options[0].ratio").value(nullValue()))
                .andExpect(jsonPath("$.data.uncovered_reasons[0].reason").value("minimum_care_already_unmet"))
                .andExpect(jsonPath("$.warnings[?(@.code == 'CARE_PROTECTED')]", hasSize(1)));
    }

    @Test
    void 없는_지역은_NOT_FOUND() throws Exception {
        call(YOUTH_CHEONGJU.replace("\"sigungu\":\"청주시\"", "\"sigungu\":\"없는시\""))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.field").value("profile.sigungu"));
    }
}
