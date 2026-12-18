package kr.planable.api.common;

public record ApiError(String code, String message, String field) {
}
