package kr.planable.api.llm;

import com.sun.net.httpserver.HttpServer;
import kr.planable.api.common.LlmUsage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class LlmClientTest {

    private HttpServer server;
    private String baseUrl;
    private LlmUsage usage;

    private final AtomicInteger calls = new AtomicInteger();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0
        );

        server.start();

        baseUrl = "http://127.0.0.1:"
                + server.getAddress().getPort() + "/v1";

        usage = new LlmUsage();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private OpenAiLlmClient client(String apiKey) {
        return new OpenAiLlmClient(
                apiKey,
                baseUrl,
                "gpt-4o-mini",
                Duration.ofSeconds(3),
                800,
                jsonMapper,
                usage
        );
    }

    private void respond(int status, String body) {
        server.createContext("/v1/chat/completions", exchange -> {
            calls.incrementAndGet();

            exchange.getRequestBody().readAllBytes();

            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders()
                    .add("Content-Type", "application/json");

            exchange.sendResponseHeaders(status, bytes.length);

            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    @Test
    void 키가_없으면_호출하지_않는다() {
        respond(200, "{}");

        var client = client("");

        var result = client.complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(client.available()).isFalse();
        assertThat(result).isEmpty();
        assertThat(calls.get()).isZero();
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 요청_본문에_설정값이_반영된다() {
        var client = client("test-key");

        var body = client.requestBody(
                "욕구를 분류해 주세요",
                "운동하고 싶어요"
        );

        assertThat(body.get("model"))
                .isEqualTo("gpt-4o-mini");

        assertThat(body.get("temperature"))
                .isEqualTo(0);

        assertThat(body.get("max_completion_tokens"))
                .isEqualTo(800);

        assertThat(body).isEqualTo(
                client.requestBody(
                        "욕구를 분류해 주세요",
                        "운동하고 싶어요"
                )
        );
    }

    @Test
    void 정상_응답에서_답변과_토큰수를_가져온다() {
        respond(200, """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "운동이 필요해요"
                      },
                      "finish_reason": "stop"
                    }
                  ],
                  "usage": {
                    "prompt_tokens": 30,
                    "completion_tokens": 10
                  }
                }
                """);

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isPresent();

        var answer = result.orElseThrow();

        assertThat(answer.text()).isEqualTo("운동이 필요해요");
        assertThat(answer.inputTokens()).isEqualTo(30);
        assertThat(answer.outputTokens()).isEqualTo(10);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(usage.used()).isTrue();
    }

    @Test
    void 인증_실패는_재시도하지_않는다() {
        respond(401, "{}");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(1);
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 잘못된_요청은_재시도하지_않는다() {
        respond(400, "{}");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(1);
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 호출_제한이면_한번만_재시도한다() {
        respond(429, "{}");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(2);
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 서버_오류는_한번만_재시도한다() {
        respond(500, "{}");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(calls.get()).isEqualTo(2);
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 전화번호가_남아있으면_전송하지_않는다() {
        respond(200, "{}");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "010-0000-0000 운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(calls.get()).isZero();
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 주민등록번호_형식이_있으면_전송하지_않는다() {
        respond(200, "{}");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "000000-1000000 운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(calls.get()).isZero();
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 답변이_없으면_빈_결과를_반환한다() {
        respond(200, """
                {
                  "choices": []
                }
                """);

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 응답이_JSON_형식이_아니면_빈_결과를_반환한다() {
        respond(200, "invalid json");

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(usage.used()).isFalse();
    }

    @Test
    void 출력_제한으로_잘린_답변은_사용하지_않는다() {
        respond(200, """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "운동을 하고"
                      },
                      "finish_reason": "length"
                    }
                  ]
                }
                """);

        var result = client("test-key").complete(
                "욕구를 분류해 주세요",
                "운동하고 싶어요",
                Duration.ofSeconds(3)
        );

        assertThat(result).isEmpty();
        assertThat(usage.used()).isFalse();
    }
}