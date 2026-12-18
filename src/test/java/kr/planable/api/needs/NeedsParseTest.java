package kr.planable.api.needs;

import kr.planable.api.common.LlmUsage;
import kr.planable.api.llm.LlmClient;
import kr.planable.api.llm.LlmClient.LlmResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class NeedsParseTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    LlmUsage llmUsage;

    @MockitoBean
    LlmClient llmClient;

    private static final JsonMapper JSON =
            JsonMapper.builder().build();

    private ResultActions parse(String text) throws Exception {
        return mockMvc.perform(
                post("/api/needs/parse")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsBytes(
                                Map.of("text", text)
                        ))
        );
    }

    private void fakeAi(String answer) {

        given(llmClient.available()).willReturn(true);

        given(llmClient.complete(
                anyString(),
                anyString(),
                any(Duration.class)
        )).willAnswer(invocation -> {

            llmUsage.mark();

            return Optional.of(
                    new LlmResult(answer, 30, 10)
            );
        });
    }

    @Test
    void 운동을_입력하면_운동_품목을_반환한다() throws Exception {

        parse("운동을 하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.parsed_by").value("rule"))
                .andExpect(jsonPath("$.data.needs", hasSize(1)))
                .andExpect(jsonPath("$.data.needs[0].id").value("n1"))
                .andExpect(jsonPath("$.data.needs[0].item").value("fitness"))
                .andExpect(jsonPath("$.data.needs[0].domain")
                        .value("physical_health"))
                .andExpect(jsonPath("$.data.needs[0].confirmed")
                        .value(false))
                .andExpect(jsonPath("$.meta.llm_used").value(false));
    }

    @Test
    void 여러_욕구를_한번에_분석한다() throws Exception {

        parse("운동도 하고 직업훈련도 받고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs", hasSize(2)))
                .andExpect(jsonPath(
                        "$.data.needs[*].item",
                        containsInAnyOrder("fitness", "job_training")
                ));
    }

    @Test
    void 가중치가_높은_품목을_먼저_반환한다() throws Exception {

        parse("운동과 직업훈련이 필요해요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("job_training"))
                .andExpect(jsonPath("$.data.needs[1].item")
                        .value("fitness"));
    }

    @Test
    void 동일한_품목은_한번만_반환한다() throws Exception {

        parse("운동하고 재활운동도 하고 운동도 하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs", hasSize(1)))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("fitness"));
    }

    @Test
    void 긴_낱말을_먼저_찾는다() throws Exception {

        parse("심리운동을 하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs", hasSize(1)))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("dev_rehab"))
                .andExpect(jsonPath("$.data.needs[0].evidence")
                        .value("심리운동"));
    }

    @Test
    void 품목이_있으면_같은_영역은_중복하지_않는다() throws Exception {

        parse("운동으로 건강을 챙기고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs", hasSize(1)))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("fitness"));
    }

    @Test
    void 영역만_입력하면_품목을_임의로_정하지_않는다() throws Exception {

        parse("건강을 챙기고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs", hasSize(1)))
                .andExpect(jsonPath("$.data.needs[0].domain")
                        .value("physical_health"))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value(nullValue()));
    }

    @Test
    void 전화번호를_제거하고_경고를_반환한다() throws Exception {

        String response = parse("010-0000-0000 운동을 하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed_kinds",
                        contains("연락처")))
                .andExpect(jsonPath("$.warnings[*].code",
                        hasItem("PII_REMOVED")))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("fitness"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response).doesNotContain("010-0000-0000");
    }

    @Test
    void 개인정보가_없으면_경고가_없다() throws Exception {

        parse("운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed_kinds", hasSize(0)))
                .andExpect(jsonPath("$.warnings", hasSize(0)));
    }

    @Test
    void 빈_문장은_거절한다() throws Exception {

        parse("   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code")
                        .value("INVALID_INPUT"));
    }

    @Test
    void 입력은_500자까지_허용한다() throws Exception {

        parse("가".repeat(500))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void 입력이_500자를_초과하면_413을_반환한다() throws Exception {

        parse("가".repeat(501))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code")
                        .value("TEXT_TOO_LONG"));
    }

    @Test
    void 매칭되는_낱말이_없으면_빈_목록을_반환한다() throws Exception {

        given(llmClient.available()).willReturn(true);

        parse("안녕하세요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.needs", hasSize(0)))
                .andExpect(jsonPath("$.data.parsed_by").value("rule"));

        verify(llmClient, never()).complete(
                anyString(),
                anyString(),
                any(Duration.class)
        );
    }

    @Test
    void 지출_확인이_필요한_표현을_반환한다() throws Exception {

        parse("운동하고 담배와 복권을 사고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.data.forbidden_mentions",
                        containsInAnyOrder("담배", "복권")
                ));
    }

    @Test
    void 모든_욕구는_미확인_상태로_반환한다() throws Exception {

        parse("운동과 직업훈련이 필요해요")
                .andExpect(status().isOk())
                .andExpect(jsonPath(
                        "$.data.needs[*].confirmed",
                        everyItem(is(false))
                ));
    }

    @Test
    void AI가_선택한_욕구만_반환한다() throws Exception {

        fakeAi("""
                {
                  "selected_ids": ["n1"]
                }
                """);

        parse("운동은 필요 없고 직업훈련을 받고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parsed_by").value("llm"))
                .andExpect(jsonPath("$.data.needs", hasSize(1)))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("job_training"))
                .andExpect(jsonPath("$.data.needs[0].confirmed")
                        .value(false))
                .andExpect(jsonPath("$.meta.llm_used").value(true));
    }

    @Test
    void AI가_빈_목록을_선택할_수_있다() throws Exception {

        fakeAi("""
                {
                  "selected_ids": []
                }
                """);

        parse("운동은 필요 없어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parsed_by").value("llm"))
                .andExpect(jsonPath("$.data.needs", hasSize(0)))
                .andExpect(jsonPath("$.meta.llm_used").value(true));
    }

    @Test
    void AI_호출이_실패하면_규칙_결과를_사용한다() throws Exception {

        given(llmClient.available()).willReturn(true);

        given(llmClient.complete(
                anyString(),
                anyString(),
                any(Duration.class)
        )).willReturn(Optional.empty());

        parse("운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parsed_by").value("rule"))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("fitness"))
                .andExpect(jsonPath("$.meta.llm_used").value(false));
    }

    @Test
    void AI가_없는_ID를_보내면_규칙_결과를_유지한다() throws Exception {

        fakeAi("""
                {
                  "selected_ids": ["n999"]
                }
                """);

        parse("운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parsed_by").value("rule"))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("fitness"))
                .andExpect(jsonPath("$.meta.llm_used").value(true));
    }

    @Test
    void AI의_JSON이_잘못되면_규칙_결과를_사용한다() throws Exception {

        fakeAi("잘못된 응답");

        parse("운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parsed_by").value("rule"))
                .andExpect(jsonPath("$.data.needs[0].item")
                        .value("fitness"));
    }

    @Test
    void 사용자_원문과_연락처를_AI에_전달하지_않는다() throws Exception {

        fakeAi("""
                {
                  "selected_ids": ["n1"]
                }
                """);

        parse("홍길동 010-0000-0000 운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parsed_by").value("llm"));

        var captor = ArgumentCaptor.forClass(String.class);

        verify(llmClient).complete(
                anyString(),
                captor.capture(),
                any(Duration.class)
        );

        String sent = captor.getValue();

        assertThat(sent).doesNotContain("010-0000-0000");
        assertThat(sent).doesNotContain("홍길동");
        assertThat(sent).contains("운동");
    }

    @Test
    void AI_사용여부는_다음_요청에_남지_않는다() throws Exception {

        fakeAi("""
                {
                  "selected_ids": ["n1"]
                }
                """);

        parse("운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.llm_used").value(true));

        given(llmClient.available()).willReturn(false);

        parse("운동하고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.llm_used").value(false))
                .andExpect(jsonPath("$.data.parsed_by").value("rule"));
    }
}