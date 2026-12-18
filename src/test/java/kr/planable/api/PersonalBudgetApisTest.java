package kr.planable.api;

import kr.planable.api.budget.BudgetCalculator;
import kr.planable.api.llm.LlmClient;
import kr.planable.api.plan.EngineClient;
import kr.planable.api.plan.EngineDtos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PersonalBudgetApisTest {

    private static final String INPUT = """
            {
              "profile":{"age_group":"youth","disability_types":["physical"],"sido":"충북","sigungu":"청주시"},
              "benefits":[{"type":"activity_support","tier":"8","ratio":10,"family_caregiver":false}],
              "needs":[
                {"id":"n1","domain":"physical_health","item":"fitness","label":"비공개이름의 운동","confirmed":true},
                {"id":"n2","domain":"work","item":"job_training","label":"직업훈련","confirmed":true}
              ],
              "priority":["work"],"constraints":{},"mobility_difficulty":true,
              "locks":{"fixed":[],"excluded":[]},"entered_by":"self"
            }
            """;

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @MockitoBean EngineClient engine;
    @MockitoBean LlmClient llm;

    @BeforeEach
    void shortlist() {
        given(engine.solve(any(), any())).willAnswer(call -> {
            Map<String, Object> req = call.getArgument(0);
            EngineDtos.Case input = (EngineDtos.Case) req.get("case");
            var items = input.items().stream()
                    .filter(item -> Set.of("fitness", "job_training", "counseling").contains(item.key()))
                    .filter(item -> !input.excluded().contains(item.key())).toList();
            var gates = items.stream().collect(Collectors.toMap(EngineDtos.Item::key, item -> "allow"));
            var rows = items.stream().map(item -> Map.of("id", item.key(), "nominal_won", item.price(),
                    "upper_won", item.upperPrice(), "units", item.units(), "one_time", item.oneTime())).toList();
            return Map.of("status", "ok", "item_gates", gates, "policy_version", "test",
                    "plans", Map.of("균형", Map.of("items", rows, "budgeted_won", 10_000,
                            "remaining_convertible_won", 10_000, "status", "draft")));
        });
    }

    @Test
    void glossaryListsAllTermsWithSourcesAndEightVideos() throws Exception {
        var result = mvc.perform(get("/api/meta/glossary")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(30)).andReturn();
        var items = json.readTree(result.getResponse().getContentAsByteArray()).path("data").path("items");
        int videos = 0;
        for (var term : items) {
            assertThat(term.path("plain_text").asString()).isNotBlank();
            assertThat(term.path("source_id").asString()).isNotBlank();
            if (term.path("sign_video_url").isString()) {
                assertThat(term.path("sign_video_url").asString()).startsWith("https://sldict.korean.go.kr/").endsWith(".mp4");
                videos++;
            }
        }
        assertThat(videos).isEqualTo(8);
    }

    @Test
    void glossarySearchTrimsQueryAndReturnsEmptyListForNoMatch() throws Exception {
        mvc.perform(get("/api/meta/glossary").param("q", " 재활 "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[?(@.term == '재활')].sign_video_url", hasItem(endsWith(".mp4"))));
        mvc.perform(get("/api/meta/glossary").param("q", "없는검색어"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void explanationUsesBackendBudgetAndKeepsUserLabelsOutOfModel() throws Exception {
        given(llm.available()).willReturn(true);
        given(llm.complete(anyString(), anyString(), any(Duration.class))).willAnswer(call -> {
            String payload = call.getArgument(1);
            assertThat(payload).doesNotContain("비공개이름", "466500", "466,500", "청주시", "age_group");
            var candidates = json.readTree(payload);
            var reasons = new ArrayList<JsonNode>();
            candidates.path("reason_choices").forEach(choices -> reasons.add(choices.get(1)));
            return answer(json.writeValueAsString(Map.of("summary", candidates.path("summaries").get(1),
                    "reasons", reasons)));
        });
        plan("/api/explain", INPUT, "\"option_kind\":\"balanced\",\"mode\":\"plan\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.generated_by").value("llm"))
                .andExpect(jsonPath("$.data.reasons", hasItem(containsString("466,500원"))))
                .andExpect(jsonPath("$.data.reasons", hasItem(containsString("몸 건강"))))
                .andExpect(jsonPath("$.data.reasons", hasItem(containsString("활동지원 시간"))))
                .andExpect(jsonPath("$.meta.llm_used").value(true));
    }

    @Test
    void explanationFallsBackWhenModelInventsAnAmount() throws Exception {
        replyWith("""
                {"summary":"지원금은 999원이에요.","reasons":[]}
                """);
        plan("/api/explain", INPUT, "\"mode\":\"item\",\"service\":\"fitness\"")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.generated_by").value("template"))
                .andExpect(jsonPath("$.data.summary", not(containsString("999"))))
                .andExpect(jsonPath("$.meta.llm_used").value(false));
    }

    @Test
    void explanationOfKeepCurrentPreservesCareAndRejectsMissingItem() throws Exception {
        plan("/api/explain", INPUT, "\"option_kind\":\"keep_current\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reasons", hasItem("줄어드는 활동지원 시간은 없어요.")));
        plan("/api/explain", INPUT, "\"mode\":\"item\",\"service\":\"assistive\"").andExpect(status().isNotFound());
        plan("/api/explain", INPUT, "\"mode\":\"item\"").andExpect(status().isBadRequest());
    }

    @Test
    void easyTextPreservesNegationDatesAndAmounts() throws Exception {
        given(llm.available()).willReturn(true);
        given(llm.complete(anyString(), anyString(), any(Duration.class))).willAnswer(call -> {
            String payload = call.getArgument(1);
            assertThat(payload).doesNotContain("2026", "466,500", "10%", "신청 기간");
            return answer("""
                    {"replacements":{"전환할 수 없습니다":"옮겨 쓸 수 없어요"}}
                    """);
        });
        String text = "신청 기간은 2026-12-01부터 2026-12-31까지입니다. 급여 466,500원의 10%를 전환할 수 없습니다.";
        call("/api/easy-text", Map.of("text", text)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.easy_text").value(text.replace("전환할 수 없습니다", "옮겨 쓸 수 없어요")))
                .andExpect(jsonPath("$.data.removed_kinds").isEmpty())
                .andExpect(jsonPath("$.meta.llm_used").value(true));
    }

    @Test
    void easyTextKeepsMaskedTextLocalAndReturnsTerms() throws Exception {
        given(llm.available()).willReturn(true);
        call("/api/easy-text", Map.of("text", "010-1234-5678 기존 급여액의 15%를 전환할 수 있습니다."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.easy_text", not(containsString("010-"))))
                .andExpect(jsonPath("$.data.easy_text", containsString("15%")))
                .andExpect(jsonPath("$.data.terms[*].term", hasItem("급여")))
                .andExpect(jsonPath("$.data.removed_kinds[0]").value("연락처"))
                .andExpect(jsonPath("$.data.generated_by").value("template"));
        verify(llm, never()).complete(anyString(), anyString(), any());
    }

    @Test
    void easyTextRejectsChangedConditionsAndValidatesOriginalLength() throws Exception {
        replyWith("""
                {"replacements":{"전환할 수 없습니다":"전환할 수 있어요"}}
                """);
        call("/api/easy-text", Map.of("text", "10%를 전환할 수 없습니다.")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.easy_text").value("10%를 전환할 수 없습니다."))
                .andExpect(jsonPath("$.meta.llm_used").value(false));
        call("/api/easy-text", Map.of("text", "가".repeat(501))).andExpect(status().isPayloadTooLarge());
        call("/api/easy-text", Map.of("text", " ")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({
            "도박하는 데 쓰고 싶어요,forbidden",
            "세금과 공과금을 내고 싶어요,forbidden",
            "생활비에 보태고 싶어요,forbidden",
            "가족이 돌봐 주는 비용(가족돌봄비)으로 쓰고 싶어요,forbidden",
            "빚을 갚는 데 쓰고 싶어요,forbidden",
            "개인예산으로 저축하고 싶어요,forbidden",
            "담배를 사고 싶어요,forbidden",
            "담배를 끊기 위한 상담을 받고 싶어요,review_required",
            "미술 소품을 사고 싶어요,review_required",
            "노트북을 사고 싶어요,review_required",
            "병원비를 내고 싶어요,conditional",
            "건강보험 본인부담금을 내고 싶어요,forbidden",
            "새로운 활동에 쓰고 싶어요,review_required"
    })
    void eligibilityDistinguishesExpenseFromMention(String text, String verdict) throws Exception {
        call("/api/eligibility/check", Map.of("text", text)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verdict").value(verdict))
                .andExpect(jsonPath("$.meta.llm_used").value(false));
    }

    @Test
    void eligibilityChecksConditionsAndReturnsSources() throws Exception {
        var facts = Map.of("text", "헬스장에서 개인 운동지도를 받고 싶어요", "service", "fitness",
                "included_in_plan", true, "disability_related", true, "provider_relation", "non_family");
        call("/api/eligibility/check", facts).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verdict").value("allowed"))
                .andExpect(jsonPath("$.data.sources[0].url", containsString("daedeok.go.kr")));
        call("/api/eligibility/check", Map.of("text", facts.get("text"), "service", "fitness"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verdict").value("conditional"))
                .andExpect(jsonPath("$.data.questions").isNotEmpty());
        call("/api/eligibility/check", Map.of("service", "fitness", "included_in_plan", false,
                "provider_relation", "family", "disability_related", false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verdict").value("forbidden"))
                .andExpect(jsonPath("$.data.matched_rules[*].category_code", hasItem("FAMILY_SERVICE")))
                .andExpect(jsonPath("$.data.matched_rules[*].category_code", hasItem("OUTSIDE_PLAN")))
                .andExpect(jsonPath("$.data.matched_rules[*].category_code", hasItem("UNRELATED")));
    }

    @Test
    void eligibilitySendsConflictsForReviewAndRejectsBadInput() throws Exception {
        call("/api/eligibility/check", Map.of("text", "헬스장에서 개인 운동지도를 받고 복권을 사고 싶어요", "service", "fitness",
                "included_in_plan", true, "disability_related", true, "provider_relation", "non_family"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verdict").value("review_required"))
                .andExpect(jsonPath("$.data.requires_review").value(true));
        call("/api/eligibility/check", Map.of("service", "missing")).andExpect(status().isBadRequest());
        call("/api/eligibility/check", Map.of()).andExpect(status().isBadRequest());
        call("/api/eligibility/check", Map.of("text", "가".repeat(501))).andExpect(status().isPayloadTooLarge());
    }

    @Test
    void reviseAppliesCommandsInOrderAndComparesThePlans() throws Exception {
        plan("/api/plans/revise", INPUT, """
                "commands":[{"type":"SET_RATIO","ratio":15},{"type":"FIX_ITEM","service":"counseling"},
                  {"type":"EXCLUDE_ITEM","service":"fitness"},{"type":"SET_PRIORITY","priority":["mental_health","work"]}]
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revised_input.locks.fixed[0]").value("counseling"))
                .andExpect(jsonPath("$.data.revised_input.locks.excluded[0]").value("fitness"))
                .andExpect(jsonPath("$.data.revised_input.priority[0]").value("mental_health"))
                .andExpect(jsonPath("$.data.revised_input.needs[0].confirmed").value(true))
                .andExpect(jsonPath("$.data.revised_input.mobility_difficulty").value(true))
                .andExpect(jsonPath("$.data.revised_input.entered_by").value("self"))
                .andExpect(jsonPath("$.data.before.ratio").value(10)).andExpect(jsonPath("$.data.after.ratio").value(15))
                .andExpect(jsonPath("$.data.diff.budget_change_krw").value(233250))
                .andExpect(jsonPath("$.data.diff.care_minutes_lost_change").value(
                        BudgetCalculator.careMinutesLost(4_665_000, 15, 17_270)
                                - BudgetCalculator.careMinutesLost(4_665_000, 10, 17_270)))
                .andExpect(jsonPath("$.data.diff.added_items[*].service", hasItem("counseling")))
                .andExpect(jsonPath("$.data.diff.removed_items[*].service", hasItem("fitness")))
                .andExpect(jsonPath("$.data.applied_commands.length()").value(4));
    }

    @Test
    void reviseUndoesLocksAndKeepsThePreviousPlanForComparison() throws Exception {
        String locked = INPUT.replace("\"fixed\":[],\"excluded\":[]",
                "\"fixed\":[\"counseling\"],\"excluded\":[\"fitness\"]");
        plan("/api/plans/revise", locked, """
                "commands":[{"type":"UNFIX_ITEM","service":"counseling"},{"type":"INCLUDE_ITEM","service":"fitness"},
                  {"type":"FIX_ITEM","service":"job_training"},{"type":"RESET_LOCKS"},{"type":"SET_RATIO","ratio":20}]
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.before.items[*].service", hasItem("counseling")))
                .andExpect(jsonPath("$.data.after.items[*].service", hasItem("fitness")))
                .andExpect(jsonPath("$.data.revised_input.locks.fixed").isEmpty())
                .andExpect(jsonPath("$.data.revised_input.locks.excluded").isEmpty())
                .andExpect(jsonPath("$.data.after.ratio").value(20));
    }

    @Test
    void reviseRetainsCareProtectionWhenTheSelectedOptionDisappears() throws Exception {
        String protectedInput = INPUT.replace("\"constraints\":{}", "\"constraints\":{\"min_care_minutes\":13500}");
        plan("/api/plans/revise", protectedInput, "\"commands\":[{\"type\":\"SET_RATIO\",\"ratio\":20}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.before.ratio").value(10))
                .andExpect(jsonPath("$.data.after").value(nullValue()))
                .andExpect(jsonPath("$.data.diff").value(nullValue()))
                .andExpect(jsonPath("$.data.options.options[0].kind").value("keep_current"))
                .andExpect(jsonPath("$.warnings[*].code", hasItem("REVISED_OPTION_UNAVAILABLE")))
                .andExpect(jsonPath("$.warnings[*].code", hasItem("CARE_PROTECTED")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[{\"type\":\"SET_RATIO\",\"ratio\":0}]",
            "[{\"type\":\"SET_PRIORITY\",\"priority\":[\"n1\"]}]",
            "[{\"type\":\"FIX_ITEM\",\"service\":\"missing\"}]",
            "[{\"type\":\"FIX_ITEM\",\"service\":\"fitness\"},{\"type\":\"EXCLUDE_ITEM\",\"service\":\"fitness\"}]",
            "[{\"type\":\"UNKNOWN\"}]",
            "[null]",
            "[]"
    })
    void reviseRejectsInvalidCommands(String commands) throws Exception {
        plan("/api/plans/revise", INPUT, "\"commands\":" + commands).andExpect(status().isBadRequest());
    }

    private void replyWith(String response) {
        given(llm.available()).willReturn(true);
        given(llm.complete(anyString(), anyString(), any())).willReturn(answer(response));
    }

    private static Optional<LlmClient.LlmResult> answer(String response) {
        return Optional.of(new LlmClient.LlmResult(response, 10, 10));
    }

    private ResultActions call(String path, Map<String, ?> body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions plan(String path, String input, String fields) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content("{\"input\":" + input + "," + fields + "}"));
    }
}
