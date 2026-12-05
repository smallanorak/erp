package com.liteerp.common.context;

/**
 * 当前请求的链路标识（traceId）持有者。
 *
 * <p>为什么不用直接依赖 SLF4J 的 MDC：{@link com.liteerp.common.api.Result} 在 lite-erp-common 里，
 * 而 lite-erp-common 不该反向依赖日志实现；这里用一个极轻的 ThreadLocal，
 * 由框架层的过滤器写入，结果对象与日志两边各取所需。
 */
public final class TraceContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TraceContext() {
    }

    public static void set(String traceId) {
        CURRENT.set(traceId);
    }

    public static String get() {
        return CURRENT.get();
    }

    /** 线程池复用场景必须清理，否则下一个请求会带着上一个请求的 traceId。 */
    public static void clear() {
        CURRENT.remove();
    }
}