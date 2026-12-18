package kr.planable.api.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 에러를 공통 봉투로 바꾸고, 모든 ApiResponse 에 meta 를 응답 직전에 채운다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler implements ResponseBodyAdvice<Object> {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final Pattern CAMEL = Pattern.compile("([a-z0-9])([A-Z])");

    private final String dataVersion;
    private final LlmUsage llmUsage;

    public GlobalExceptionHandler(@Value("${app.data-version}") String dataVersion,
                                  LlmUsage llmUsage) {
        this.dataVersion = dataVersion;
        this.llmUsage = llmUsage;
    }

    // ---- 응답 직전 meta 채우기 ----

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body instanceof ApiResponse<?> api) {
            long elapsed = request instanceof ServletServerHttpRequest servlet
                    ? ElapsedTimeFilter.elapsedMs(servlet.getServletRequest())
                    : 0L;
            return api.withMeta(ApiMeta.of(dataVersion, elapsed, llmUsage.used()));
        }
        return body;
    }

    // ---- 예외 처리 ----

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse<Void>> handleApi(ApiException e) {
        return build(e.errorCode(), e.getMessage(), e.field());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotValid(MethodArgumentNotValidException e) {
        FieldError fe = e.getBindingResult().getFieldError();
        return build(ErrorCode.INVALID_INPUT, null, fe == null ? null : toSnakePath(fe.getField()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraint(ConstraintViolationException e) {
        String field = e.getConstraintViolations().stream()
                .findFirst()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .map(GlobalExceptionHandler::lastNode)
                .map(GlobalExceptionHandler::toSnakePath)
                .orElse(null);
        return build(ErrorCode.INVALID_INPUT, null, field);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodValidation(HandlerMethodValidationException e) {
        String field = e.getParameterValidationResults().stream()
                .findFirst()
                .map(r -> r.getMethodParameter().getParameterName())
                .map(GlobalExceptionHandler::toSnakePath)
                .orElse(null);
        return build(ErrorCode.INVALID_INPUT, null, field);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingParam(MissingServletRequestParameterException e) {
        return build(ErrorCode.INVALID_INPUT, null, e.getParameterName());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return build(ErrorCode.INVALID_INPUT, null, e.getName());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException e) {
        return build(ErrorCode.INVALID_INPUT, null, null);
    }

    @ExceptionHandler({NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class})
    public ResponseEntity<ApiResponse<Void>> handleNotFound(Exception e) {
        return build(ErrorCode.NOT_FOUND, null, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e, HttpServletRequest request) {
        log.error("처리하지 못한 예외: {} {}", request.getMethod(), request.getRequestURI(), e);
        return build(ErrorCode.INTERNAL_ERROR, null, null);
    }

    private static ResponseEntity<ApiResponse<Void>> build(ErrorCode code, String message, String field) {
        String msg = message == null ? code.defaultMessage() : message;
        return ResponseEntity.status(code.status())
                .body(ApiResponse.fail(new ApiError(code.name(), msg, field)));
    }

    private static String lastNode(String propertyPath) {
        // "getOptions.sido" 처럼 메서드 이름이 앞에 붙으므로 첫 마디를 뗀다.
        int dot = propertyPath.indexOf('.');
        return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
    }

    /** benefits[0].copayRatio → benefits[0].copay_ratio (JSON 이 snake_case 이므로). */
    static String toSnakePath(String path) {
        if (path == null) {
            return null;
        }
        Matcher m = CAMEL.matcher(path);
        return m.replaceAll("$1_$2").toLowerCase(Locale.ROOT);
    }
}
