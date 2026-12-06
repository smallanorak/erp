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
    public static final String MDC_KEY = TraceContext.MDC_KEY;

    /** 超过这个耗时就单独告警一行，便于 grep。 */
    private static final long SLOW_MS = 1000L;

    /** 异步派发回来时复用同一个号，不重新生成、不重复写响应头。 */
    private static final String APPLIED_ATTR = TraceIdFilter.class.getName() + ".applied";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long start = System.nanoTime();
        String traceId = (String) request.getAttribute(APPLIED_ATTR);
        boolean firstPass = traceId == null;
        if (firstPass) {
            // 上游（网关 / 前端重试）带了就复用，便于把同一次用户操作串起来
            traceId = resolve(request.getHeader(HEADER));
            request.setAttribute(APPLIED_ATTR, traceId);
            response.setHeader(HEADER, traceId);
        }

        TraceContext.set(traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            if (firstPass) {
                long ms = (System.nanoTime() - start) / 1_000_000L;
                int status = response.getStatus();
                if (ms >= SLOW_MS) {
                    log.warn("慢请求 {} {} -> {} {}ms", request.getMethod(), request.getRequestURI(), status, ms);
                } else {
                    log.debug("{} {} -> {} {}ms", request.getMethod(), request.getRequestURI(), status, ms);
                }
            }
            TraceContext.clear();
        }
    }

    /** 流式响应与异步派发会二次进入过滤器链，必须重新注入，否则回调线程日志没有号。 */
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    /** 上游值只保留安全字符并截断，不合法则生成新号。 */
    private String resolve(String raw) {
        if (StringUtils.hasText(raw)) {
            StringBuilder sb = new StringBuilder(Math.min(raw.length(), 64));
            for (int i = 0; i < raw.length() && sb.length() < 64; i++) {
                char c = raw.charAt(i);
                boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                        || c == '-' || c == '_' || c == '.';
                if (ok) {
                    sb.append(c);
                }
            }
            if (!sb.isEmpty()) {
                return sb.toString();
            }
        }
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}