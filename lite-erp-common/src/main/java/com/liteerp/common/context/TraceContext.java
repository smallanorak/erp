package com.liteerp.common.context;

import org.slf4j.MDC;

/**
 * 当前请求的链路标识（traceId）持有者。
 *
 * <p>同时写 ThreadLocal 与 MDC：前者给 {@link com.liteerp.common.api.Result} 这类
 * 结果对象用（lite-erp-common 不能反向依赖日志实现，slf4j-api 除外），
 * 后者给日志 pattern 里的 {@code %X{traceId:-}} 用。两者必须同源，
 * 否则响应里的号与日志里的号对不上。</p>
 */
public final class TraceContext {

    /** 与日志 pattern 里的占位名一致。 */
    public static final String MDC_KEY = "traceId";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TraceContext() {
    }

    public static void set(String traceId) {
        CURRENT.set(traceId);
        if (traceId == null) {
            MDC.remove(MDC_KEY);
        } else {
            MDC.put(MDC_KEY, traceId);
        }
    }

    public static String get() {
        return CURRENT.get();
    }

    /** 线程池复用场景必须清理，否则下一个请求会带着上一个请求的 traceId。 */
    public static void clear() {
        CURRENT.remove();
        MDC.remove(MDC_KEY);
    }

    /**
     * 把当前 traceId 带到工作线程：提交时捕获，执行时注入，结束后清理。
     *
     * <p>用于流式问答这类明确换线程的场景，避免线程池里日志 traceId 为空。</p>
     */
    public static Runnable wrap(Runnable task) {
        String captured = CURRENT.get();
        return () -> {
            set(captured);
            try {
                task.run();
            } finally {
                clear();
            }
        };
    }

    /** 给非请求线程（定时任务等）临时打上标识，执行完还原，不污染线程。 */
    public static Runnable withTrace(String traceId, Runnable task) {
        return () -> {
            String previous = CURRENT.get();
            set(traceId);
            try {
                task.run();
            } finally {
                set(previous);
                if (previous == null) {
                    CURRENT.remove();
                }
            }
        };
    }
}