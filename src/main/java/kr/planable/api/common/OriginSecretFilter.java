package kr.planable.api.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * app.origin-secret 이 설정돼 있으면 /api/** 요청에 같은 X-Origin-Secret 헤더가 있어야 한다.
 * 비어 있으면(로컬 개발) 아무것도 하지 않는다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class OriginSecretFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Origin-Secret";

    private final byte[] secret;
    private final String dataVersion;
    private final JsonMapper jsonMapper;

    public OriginSecretFilter(@Value("${app.origin-secret:}") String secret,
                              @Value("${app.data-version}") String dataVersion,
                              JsonMapper jsonMapper) {
        this.secret = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        this.dataVersion = dataVersion;
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (secret.length == 0) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!path.startsWith("/api/")) {
            return true;
        }
        return path.equals("/api/health");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        if (given != null && MessageDigest.isEqual(secret, given.getBytes(StandardCharsets.UTF_8))) {
            chain.doFilter(request, response);
            return;
        }
        ErrorCode code = ErrorCode.FORBIDDEN;
        ApiResponse<Void> body = ApiResponse.fail(new ApiError(code.name(), code.defaultMessage(), null))
                .withMeta(ApiMeta.of(dataVersion, ElapsedTimeFilter.elapsedMs(request)));
        response.setStatus(code.status().value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), body);
    }
}
