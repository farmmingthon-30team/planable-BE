package kr.planable.api.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 요청 시작 시각을 기록한다. meta.elapsed_ms 계산에 쓴다. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ElapsedTimeFilter extends OncePerRequestFilter {

    public static final String START_NANOS_ATTR = ElapsedTimeFilter.class.getName() + ".START_NANOS";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        request.setAttribute(START_NANOS_ATTR, System.nanoTime());
        chain.doFilter(request, response);
    }

    public static long elapsedMs(HttpServletRequest request) {
        Object start = request.getAttribute(START_NANOS_ATTR);
        if (start instanceof Long nanos) {
            return (System.nanoTime() - nanos) / 1_000_000L;
        }
        return 0L;
    }
}
