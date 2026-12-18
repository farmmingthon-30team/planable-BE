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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReportTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    EngineClient engine;

    private static final JsonMapper JSON =
            JsonMapper.builder().build();

    //테스트용 가짜 추천 엔진
    private void fakeEngine(Set<String> wanted) {

        given(engine.solve(any(), any())).willAnswer(inv -> {

            var request = (Map<?, ?>) inv.getArgument(0);

            EngineDtos.Case c =
                    (EngineDtos.Case) request.get("case");

            Map<String, Object> gates =
                    new LinkedHashMap<>();

            List<Map<String, Object>> items =
                    new ArrayList<>();

            for (var item : c.items()) {

                gates.put(item.key(), "allow");

                if (wanted.contains(item.key())) {

                    items.add(Map.of(
                            "id", item.key(),
                            "nominal_won", item.price(),
                            "upper_won", item.upperPrice(),
                            "units", item.units(),
                            "one_time", item.oneTime()
                    ));
                }
            }

            Map<String, Object> plan =
                    new LinkedHashMap<>();

            plan.put("items", items);

            plan.put(
                    "budgeted_won",
                    items.stream()
                            .mapToInt(i ->
                                    (Integer) i.get("nominal_won"))
                            .sum()
            );

            plan.put("remaining_convertible_won", 0);
            plan.put("care_lost_minutes", 1);
            plan.put("goal_coverage", Map.of("a", 1.0));
            plan.put("status", "draft");

            Map<String, Object> result =
                    new LinkedHashMap<>();

            result.put("status", "ok");
            result.put("item_gates", gates);
            result.put("plans", Map.of("균형", plan));

            return result;
        });
    }

    //실제 API 요청을 테스트하는 공통 메서드
    private JsonNode request(
            String url,
            String body
    ) throws Exception {

        String response = mockMvc.perform(
                        post(url)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)
                )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return JSON.readTree(response);
    }

    //계획서 요청
    private JsonNode report(
            String input,
            Integer ratio
    ) throws Exception {

        String body = """
                {
                  "input": %s,
                  "option_kind": "balanced",
                  "ratio": %s
                }
                """.formatted(input, ratio);

        return request("/api/report", body);
    }

    //계획서 5개 섹션 확인
    @Test
    void 계획서_5개_섹션_생성() throws Exception {

        fakeEngine(Set.of(
                "counseling",
                "job_training"
        ));

        String input = PlanDetailTest.input(
                "충북",
                "청주시",
                PlanDetailTest.COUNSEL_JOB
        );

        var result = report(input, 10);

        var data = result.path("data");
        var sections = data.path("sections");

        assertThat(result.path("success").asBoolean())
                .isTrue();

        assertThat(data.path("form_version").asString())
                .isEqualTo("2026-team-v1");

        assertThat(sections.size())
                .isEqualTo(5);

        assertThat(sections.has("profile")).isTrue();
        assertThat(sections.has("benefits")).isTrue();
        assertThat(sections.has("transfer")).isTrue();
        assertThat(sections.has("needs")).isTrue();
        assertThat(sections.has("checks")).isTrue();

        assertThat(
                sections.path("transfer")
                        .path("ratio")
                        .asInt()
        ).isEqualTo(10);

        assertThat(
                sections.path("transfer")
                        .path("months")
                        .size()
        ).isEqualTo(6);

        assertThat(
                sections.path("benefits").size()
        ).isEqualTo(1);
    }

    //상세 조회 금액과 계획서 금액 비교
    @Test
    void 상세조회와_예산표_합계_일치() throws Exception {

        fakeEngine(Set.of(
                "housing_goods",
                "job_training"
        ));

        String input = PlanDetailTest.input(
                "충북",
                "청주시",
                PlanDetailTest.HOUSING_JOB
        ).replace("\"ratio\":null", "\"ratio\":10");

        var result = report(input, 10);

        var detail = request(
                "/api/plans/detail",
                """
                {
                  "input": %s,
                  "option_kind": "balanced"
                }
                """.formatted(input)
        ).path("data");

        var table = result.path("data")
                .path("budget_table");

        long monthly = table
                .path("monthly_total_krw")
                .asLong();

        long once = table
                .path("one_time_total_krw")
                .asLong();

        long sixMonths = table
                .path("six_month_total_krw")
                .asLong();

        assertThat(monthly)
                .isEqualTo(detail.path("monthly_cost_krw")
                        .asLong());

        assertThat(once)
                .isEqualTo(detail.path("one_time_cost_krw")
                        .asLong());

        assertThat(once).isGreaterThan(0);

        assertThat(monthly).isGreaterThan(0);

        assertThat(sixMonths)
                .isEqualTo(monthly * 6 + once);

        long expense = result.path("data")
                .path("sections")
                .path("transfer")
                .path("expense_total_krw")
                .asLong();

        assertThat(sixMonths).isEqualTo(expense);
    }

    //필수 돌봄 보호
    @Test
    void 필수돌봄_보호시_0퍼센트_계획서() throws Exception {

        long minimumCare =
                BudgetCalculator.totalCareMinutes(
                        4665000,
                        17270
                ) - 1000;

        String input = PlanDetailTest.input(
                "충북",
                "청주시",
                PlanDetailTest.COUNSEL_JOB
        );

        input = input.replace(
                "\"priority\":[]",
                "\"priority\":[],\"constraints\":"
                        + "{\"min_care_minutes\":"
                        + minimumCare + "}"
        );

        var result = report(input, null);

        var transfer = result.path("data")
                .path("sections")
                .path("transfer");

        assertThat(transfer.path("ratio").asInt())
                .isZero();

        assertThat(transfer.path("budget_krw").asLong())
                .isZero();

        assertThat(result.path("warnings").toString())
                .contains("CARE_PROTECTED");

        assertThat(
                result.path("data")
                        .path("budget_table")
                        .path("items")
                        .size()
        ).isZero();

        verifyNoInteractions(engine);
    }

    //이용기관이 없는 물품
    @Test
    void 기관이_없으면_직접_알아봐요() throws Exception {

        fakeEngine(Set.of(
                "daily_goods",
                "job_training"
        ));

        String input = PlanDetailTest.input(
                "충북",
                "청주시",
                PlanDetailTest.GOODS_JOB
        );

        var result = report(input, 10);

        var items = result.path("data")
                .path("budget_table")
                .path("items");

        boolean found = false;

        for (var item : items) {

            if ("daily_goods".equals(
                    item.path("service").asString()
            )) {

                found = true;

                assertThat(item.path("where").asString())
                        .isEqualTo("직접 알아봐요");
            }
        }

        assertThat(found).isTrue();
    }

    //개인정보 입력 필드가 없는지 확인
    @Test
    void 계획서에_개인정보_필드가_없다() throws Exception {

        fakeEngine(Set.of(
                "counseling",
                "job_training"
        ));

        String input = PlanDetailTest.input(
                "충북",
                "청주시",
                PlanDetailTest.COUNSEL_JOB
        );

        var result = report(input, 10);

        String data = result.path("data").toString();

        assertThat(data)
                .doesNotContain("\"name\":")
                .doesNotContain("\"birth_date\":")
                .doesNotContain("\"resident_number\":")
                .doesNotContain("\"registration_number\":");
    }

    //15% 선택이 실제 계산에 반영되는지 확인
    @Test
    void 선택한_15퍼센트_반영() throws Exception {

        fakeEngine(Set.of(
                "counseling",
                "job_training"
        ));

        String input = PlanDetailTest.input(
                "충북",
                "청주시",
                PlanDetailTest.COUNSEL_JOB
        );

        var result = report(input, 15);

        var transfer = result.path("data")
                .path("sections")
                .path("transfer");

        assertThat(transfer.path("ratio").asInt())
                .isEqualTo(15);

        long monthly = transfer
                .path("budget_krw")
                .asLong();

        long total = transfer
                .path("transfer_total_krw")
                .asLong();

        assertThat(monthly)
                .isEqualTo(
                        BudgetCalculator.budgetKrw(
                                4665000,
                                15
                        )
                );

        assertThat(total)
                .isEqualTo(monthly * 6);
    }
}