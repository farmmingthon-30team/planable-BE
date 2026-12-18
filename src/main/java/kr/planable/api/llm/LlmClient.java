package kr.planable.api.llm;

import java.time.Duration;
import java.util.Optional;

public interface LlmClient {

    boolean available();
    Optional<LlmResult> complete(String systemPrompt, String userText, Duration timeout);
    record LlmResult(String text, int inputTokens, int outputTokens) {
    }
}