package com.liteerp.framework.audit;

/**
 * 审计目标补充信息。
 *
 * <p>审计拦截器只能拿到 {@code Controller#method}，单据类操作真正想知道的是"动的是哪张单"。
 * 业务层在拿到单号后调用 {@link #set(String)}，拦截器写日志时拼在目标后面；
 * 请求结束由拦截器清理，避免线程复用把上一单的单号带到下一次请求。</p>
 */
public final class AuditTargetContext {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private AuditTargetContext() {
    }

    /** 例：{@code set("SO202612060001（销售订单）")} */
    public static void set(String detail) {
        if (detail == null || detail.isBlank()) {
            HOLDER.remove();
            return;
        }
        HOLDER.set(detail.trim());
    }

    public static String get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}