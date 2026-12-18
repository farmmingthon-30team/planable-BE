package kr.planable.api.explain;

import kr.planable.api.llm.LlmClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;

@Component
class ExplanationWriter {

    private final LlmClient llm;
    private final JsonMapper json;
    private final Duration timeout;

    ExplanationWriter(LlmClient llm, JsonMapper json, @Value("${app.openai.timeout}") Duration timeout) {
        this.llm = llm;
        this.json = json;
        this.timeout = timeout;
    }

    Optional<JsonNode> choose(String instructions, Object choices) {
        try {
            if (!llm.available()) {
                return Optional.empty();
            }
            return llm.complete(instructions, json.writeValueAsString(choices), timeout)
                    .map(result -> json.readTree(result.text()))
                    .filter(JsonNode::isObject);
        } catch (RuntimeException ignored) {
            // 제공자 응답이나 입력을 로그에 남기지 않고 기본 설명을 사용한다.
            return Optional.empty();
        }
    }
}
