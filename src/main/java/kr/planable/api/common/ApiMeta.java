package kr.planable.api.common;

public record ApiMeta(
        String engineVersion,
        String dataVersion,
        String inputHash,
        boolean llmUsed,
        long elapsedMs) {

    /** 명세상 코드에 적어도 되는 유일한 숫자. */
    public static final String ENGINE_VERSION = "2.1.0";

    public static ApiMeta of(String dataVersion, long elapsedMs) {
        return of(dataVersion, elapsedMs, false);
    }

    public static ApiMeta of(String dataVersion, long elapsedMs, boolean llmUsed) {
        return new ApiMeta(ENGINE_VERSION, dataVersion, null, llmUsed, elapsedMs);
    }
}