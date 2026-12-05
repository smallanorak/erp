package com.liteerp.common.context;

/**
 * 当前登录上下文（线程级）。
 * 由 JWT 过滤器写入，请求结束时清除。异步线程需显式传递。
 */
public final class TenantContext {

    private static final ThreadLocal<Long> TENANT = new ThreadLocal<>();
    private static final ThreadLocal<Long> USER = new ThreadLocal<>();
    private static final ThreadLocal<String> USERNAME = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Long tenantId, Long userId, String username) {
        TENANT.set(tenantId);
        USER.set(userId);
        USERNAME.set(username);
    }

    public static Long getTenantId() {
        return TENANT.get();
    }

    public static Long getUserId() {
        return USER.get();
    }

    public static String getUsername() {
        return USERNAME.get();
    }

    public static void clear() {
        TENANT.remove();
        USER.remove();
        USERNAME.remove();
    }
}