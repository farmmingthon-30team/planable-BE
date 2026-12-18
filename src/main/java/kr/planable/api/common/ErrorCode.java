package kr.planable.api.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "빠진 값이 있어요"),
    UNSUPPORTED_VALUE(HttpStatus.BAD_REQUEST, "고를 수 없는 값이에요"),
    RATIO_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "옮길 비율은 10, 15, 20 중에서 골라 주세요"),
    TEXT_TOO_LONG(HttpStatus.CONTENT_TOO_LARGE, "글이 너무 길어요. 500자 안으로 써 주세요"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "접근할 수 없어요"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "찾을 수 없어요"),
    ENGINE_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "계산이 오래 걸려요. 다시 해 볼까요?"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "문제가 생겼어요. 잠시 뒤에 다시 해 주세요");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
