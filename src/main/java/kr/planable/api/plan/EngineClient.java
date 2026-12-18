package kr.planable.api.plan;

import java.time.Duration;
import java.util.Map;

/** 파이썬 엔진 POST /solve 호출. 테스트에서는 가짜로 바꿔 끼운다. */
public interface EngineClient {

    /**
     * @param request {"case": Case, "programs": [Program]}
     * @param timeout 이 호출에 남은 시간
     * @return engine.recommend() 결과(JSON 객체)
     * @throws kr.planable.api.common.ApiException 시간 초과·연결 실패는 ENGINE_TIMEOUT
     */
    Map<String, Object> solve(Map<String, Object> request, Duration timeout);
}
