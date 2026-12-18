package kr.planable.api.plan;

import kr.planable.api.common.ApiException;
import kr.planable.api.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

@Component
public class HttpEngineClient implements EngineClient {

    private static final Logger log = LoggerFactory.getLogger(HttpEngineClient.class);
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final URI solveUri;
    private final JsonMapper jsonMapper;
    private final HttpClient http;

    public HttpEngineClient(@Value("${app.engine.url}") String engineUrl,
                            @Value("${app.engine.timeout}") Duration timeout,
                            JsonMapper jsonMapper) {
        this.solveUri = URI.create(engineUrl.replaceAll("/+$", "") + "/solve");
        this.jsonMapper = jsonMapper;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public Map<String, Object> solve(Map<String, Object> request, Duration timeout) {
        HttpRequest req = HttpRequest.newBuilder(solveUri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(jsonMapper.writeValueAsBytes(request)))
                .build();
        HttpResponse<byte[]> res;
        try {
            res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            // 시간 초과(HttpTimeoutException)·연결 거절(ConnectException) 모두 여기로 온다.
            log.warn("엔진 호출 실패: {}", e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.ENGINE_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.ENGINE_TIMEOUT);
        }
        int status = res.statusCode();
        if (status >= 500) {
            log.warn("엔진 응답 {}", status);
            throw new ApiException(ErrorCode.ENGINE_TIMEOUT);
        }
        if (status >= 400) {
            // 어댑터가 엔진 규칙에 맞지 않는 Case 를 만들었다는 뜻이므로 우리 쪽 버그다.
            log.error("엔진이 Case 를 거절함({}): {}", status, new String(res.body(), java.nio.charset.StandardCharsets.UTF_8));
            throw new ApiException(ErrorCode.INTERNAL_ERROR);
        }
        return jsonMapper.readValue(res.body(), MAP);
    }
}
