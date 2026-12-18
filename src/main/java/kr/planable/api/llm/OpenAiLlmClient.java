package kr.planable.api.llm;

import kr.planable.api.common.LlmUsage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Component
public class OpenAiLlmClient implements LlmClient {

    private static final Logger log =
            LoggerFactory.getLogger(OpenAiLlmClient.class);

    private static final Pattern PERSONAL_INFO = Pattern.compile(
            "\\d{6}\\s*[-–]?\\s*[1-8]\\d{6}"
                    + "|01[016789][\\s.–-]*\\d{3,4}[\\s.–-]*\\d{4}"
                    + "|0\\d{1,2}[\\s.–-]+\\d{3,4}[\\s.–-]+\\d{4}"
    );

    private final String apiKey;
    private final String model;
    private final int maxTokens;
    private final URI uri;
    private final HttpClient http;
    private final JsonMapper jsonMapper;
    private final LlmUsage llmUsage;

    public OpenAiLlmClient(
            @Value("${app.openai.api-key:}") String apiKey,
            @Value("${app.openai.base-url}") String baseUrl,
            @Value("${app.openai.model}") String model,
            @Value("${app.openai.timeout}") Duration timeout,
            @Value("${app.openai.max-output-tokens}") int maxTokens,
            JsonMapper jsonMapper,
            LlmUsage llmUsage
    ) {
        this.apiKey = apiKey;
        this.model = model;
        this.maxTokens = maxTokens;
        this.jsonMapper = jsonMapper;
        this.llmUsage = llmUsage;
        this.uri = URI.create(
                baseUrl.replaceAll("/+$", "") + "/chat/completions"
        );
        this.http = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
    }

    @Override
    public boolean available() {
        return !apiKey.isBlank();
    }

    @Override
    public Optional<LlmResult> complete(
            String systemPrompt,
            String userText,
            Duration timeout
    ) {
        if (!available() || userText == null || userText.isBlank()) {
            return Optional.empty();
        }

        if (PERSONAL_INFO.matcher(userText).find()) {
            return Optional.empty();
        }

        long start = System.nanoTime();
        long deadline = start + timeout.toNanos();

        try {
            byte[] body = jsonMapper.writeValueAsBytes(
                    requestBody(systemPrompt, userText)
            );

            for (int i = 0; i < 2; i++) {
                long remaining = deadline - System.nanoTime();

                if (remaining <= 0) {
                    return Optional.empty();
                }

                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofNanos(remaining))
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build();

                HttpResponse<byte[]> response = http.send(
                        request,
                        HttpResponse.BodyHandlers.ofByteArray()
                );

                int status = response.statusCode();

                if (status == 200) {
                    return parse(response.body(), start);
                }

                // 호출 제한이나 서버 오류는 한 번만 재시도한다.
                if (i == 0 && (status == 429 || status >= 500)) {
                    if (deadline - System.nanoTime() <= 500_000_000L) {
                        return Optional.empty();
                    }

                    Thread.sleep(500);
                    continue;
                }

                if (status == 401 || status == 403) {
                    log.error("OpenAI 인증 실패 ({})", status);
                } else if (status == 400) {
                    log.error("OpenAI 요청 형식 오류");
                } else {
                    log.warn("OpenAI 응답 오류 ({})", status);
                }

                return Optional.empty();
            }

        } catch (IOException e) {
            log.warn("OpenAI 연결 실패: {}",
                    e.getClass().getSimpleName());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

        } catch (RuntimeException e) {
            log.warn("OpenAI 응답 처리 실패: {}",
                    e.getClass().getSimpleName());
        }

        return Optional.empty();
    }

    Map<String, Object> requestBody(
            String systemPrompt,
            String userText
    ) {
        return Map.of(
                "model", model,
                "temperature", 0,
                "max_completion_tokens", maxTokens,
                "messages", List.of(
                        Map.of(
                                "role", "system",
                                "content", systemPrompt
                        ),
                        Map.of(
                                "role", "user",
                                "content", userText
                        )
                )
        );
    }

    private Optional<LlmResult> parse(byte[] body, long start) {

        var root = jsonMapper.readTree(body);
        var choice = root.path("choices").path(0);
        var content = choice.path("message").path("content");

        if (!content.isString() || content.asString().isBlank()) {
            return Optional.empty();
        }

        if ("length".equals(choice.path("finish_reason").asString(""))) {
            return Optional.empty();
        }

        var usage = root.path("usage");

        int inputTokens = usage.path("prompt_tokens").asInt(0);
        int outputTokens = usage.path("completion_tokens").asInt(0);

        long elapsed = (System.nanoTime() - start) / 1_000_000;

        log.info("OpenAI model={} input={} output={} elapsed={}ms",
                model, inputTokens, outputTokens, elapsed);

        llmUsage.mark();

        return Optional.of(
                new LlmResult(
                        content.asString(),
                        inputTokens,
                        outputTokens
                )
        );
    }
}