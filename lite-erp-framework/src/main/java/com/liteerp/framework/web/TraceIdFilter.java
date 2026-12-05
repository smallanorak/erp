package com.liteerp.framework.web;

import com.liteerp.common.context.TraceContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 链路标识 + 请求耗时。
 *
 * <p>目标不是做 APM，而是让用户说"保存很慢 / 报错了"时能对应到一条日志。
 * 三个出口：响应头 {@code X-Trace-Id}、响应体 {@code traceId}、日志 MDC。
 *
 * <p>顺序放在最前：JWT 过滤器、Spring Security 的异常处理都在它后面，
 * 这样 401/403 也能带上 traceId。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Trace-Id";
    public static final String MDC_KEY = "traceId";

    /** 超过这个耗时就单独告警一行，便于 grep。 */
    private static final long SLOW_MS = 1000L;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        // 上游（网关 / 前端重试）带了就复用，便于把同一次用户操作串起来
        String traceId = request.getHeader(HEADER);
        if (!StringUtils.hasText(traceId)) {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        } else if (traceId.length() > 64) {
            traceId = traceId.substring(0, 64);
        }

        TraceContext.set(traceId);
        MDC.put(MDC_KEY, traceId);
        response.setHeader(HEADER, traceId);
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000L;
            int status = response.getStatus();
            if (ms >= SLOW_MS) {
                log.warn("慢请求 {} {} -> {} {}ms", request.getMethod(), request.getRequestURI(), status, ms);
            } else {
                log.debug("{} {} -> {} {}ms", request.getMethod(), request.getRequestURI(), status, ms);
            }
            MDC.remove(MDC_KEY);
            TraceContext.clear();
        }
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return true;
    }
}