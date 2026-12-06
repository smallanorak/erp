package com.liteerp.framework.security;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 当前登录用户读取工具。
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        return user;
    }

    public static Long currentUserId() {
        Long id = TenantContext.getUserId();
        if (id != null) {
            return id;
        }
        return currentUser().getUserId();
    }

    public static Long currentTenantId() {
        Long id = TenantContext.getTenantId();
        if (id != null) {
            return id;
        }
        return currentUser().getTenantId();
    }

    /** 只用于日志：未登录时返回 "-"，不抛异常 */
    public static String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return user.getUsername();
        }
        return "-";
    }
}