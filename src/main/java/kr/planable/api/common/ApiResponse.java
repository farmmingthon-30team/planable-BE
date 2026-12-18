package kr.planable.api.common;

import java.util.List;

/**
 * 모든 응답의 공통 봉투. meta 는 응답 직전에 {@link GlobalExceptionHandler} 가 채운다.
 */
public record ApiResponse<T>(
        boolean success,
        T data,
        ApiError error,
        List<ApiWarning> warnings,
        ApiMeta meta) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, List.of(), null);
    }

    public static <T> ApiResponse<T> ok(T data, List<ApiWarning> warnings) {
        return new ApiResponse<>(true, data, null, List.copyOf(warnings), null);
    }

    public static ApiResponse<Void> fail(ApiError error) {
        return new ApiResponse<>(false, null, error, List.of(), null);
    }

    public ApiResponse<T> withMeta(ApiMeta meta) {
        return new ApiResponse<>(success, data, error, warnings, meta);
    }
}
