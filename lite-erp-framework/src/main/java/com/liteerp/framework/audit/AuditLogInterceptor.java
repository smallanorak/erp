package com.liteerp.framework.audit;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.liteerp.common.context.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.LocalDateTime;

/**
 * 操作审计拦截器。
 *
 * <p>审计是请求级横切，放在 Spring MVC 拦截器里，而不是方法级 AOP 切面：
 * 方法切面会包裹 Controller Bean，与 Spring Security 的方法安全 advisor 抢同一个代理，
 * 一旦切面先建了代理，{@code @PreAuthorize} 就织不进去，权限会被静默放开。
 * 拦截器只在请求链上读写上下文，不包裹 Bean，两类横切互不干扰。</p>
 *
 * <p>审计失败不影响主业务：catch 后仅记 error 日志，避免审计问题拖垮业务单据。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogInterceptor implements HandlerInterceptor {

    private final JdbcTemplate jdbcTemplate;

    private static final String START_ATTR = "__auditStart";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START_ATTR, System.currentTimeMillis());
        // 线程可能被复用：不清会把上一单的单号带进这次请求
        AuditTargetContext.clear();
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        try {
            if (!(handler instanceof HandlerMethod hm)) {
                return;
            }
            AuditLog ann = hm.getMethodAnnotation(AuditLog.class);
            if (ann == null) {
                return;
            }

            long start = request.getAttribute(START_ATTR) instanceof Long s ? s : System.currentTimeMillis();
            long costMs = System.currentTimeMillis() - start;
            boolean success = ex == null;
            String error = ex == null ? null : ex.getMessage();

            String target = hm.getBeanType().getSimpleName() + "#" + hm.getMethod().getName();
            // 业务层补的单号/单据类型：审批这类只有 taskId 的动作，不补就只能靠 uri 反查
            String detail = AuditTargetContext.get();
            if (detail != null && !detail.isBlank()) {
                target = target + " " + detail;
            }
            String params = request.getQueryString();
            if (params == null) {
                params = "";
            }

            jdbcTemplate.update("""
                    insert into sys_audit_log(id, tenant_id, user_id, username, module, action, target,
                                              request_uri, request_ip, params, success, error_msg, cost_ms, created_at)
                    values(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    IdWorker.getId(),
                    TenantContext.getTenantId(), TenantContext.getUserId(), TenantContext.getUsername(),
                    ann.module(), ann.action(), target,
                    truncate(request.getRequestURI(), 255), truncate(clientIp(request), 64), truncate(params, 2000),
                    success ? 1 : 0, truncate(error, 1000), costMs, LocalDateTime.now());
        } catch (Exception e) {
            log.error("审计日志写入失败", e);
        } finally {
            AuditTargetContext.clear();
        }
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
