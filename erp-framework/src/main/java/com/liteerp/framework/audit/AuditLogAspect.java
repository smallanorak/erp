package com.liteerp.framework.audit;

import com.liteerp.common.context.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/**
 * 审计切面。
 * 采用同步直插，不做异步队列：审计丢失比审计慢一毫秒更严重。
 * 审计失败不影响主业务（catch 后仅日志），但会打 error 以便监控告警。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditLogAspect {

    private final JdbcTemplate jdbcTemplate;

    @Around("@annotation(auditLog)")
    public Object around(ProceedingJoinPoint pjp, AuditLog auditLog) throws Throwable {
        long start = System.currentTimeMillis();
        boolean success = true;
        String error = null;
        try {
            return pjp.proceed();
        } catch (Throwable t) {
            success = false;
            error = t.getMessage();
            throw t;
        } finally {
            try {
                record(pjp, auditLog, success, error, System.currentTimeMillis() - start);
            } catch (Exception e) {
                log.error("审计日志写入失败", e);
            }
        }
    }

    private void record(ProceedingJoinPoint pjp, AuditLog annotation, boolean success,
                        String error, long costMs) {
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        String target = signature.getDeclaringType().getSimpleName() + "#" + signature.getName();
        HttpServletRequest request = currentRequest();
        String uri = request == null ? "" : request.getRequestURI();
        String ip = request == null ? "" : clientIp(request);
        String params = safeParams(pjp.getArgs());

        jdbcTemplate.update("""
                        insert into sys_audit_log(id, tenant_id, user_id, username, module, action, target,
                                                  request_uri, request_ip, params, success, error_msg, cost_ms, created_at)
                        values(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """,
                // 审计表由原生 SQL 写入，不经过 MyBatis-Plus 的 ID 填充，必须显式给主键
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                TenantContext.getTenantId(), TenantContext.getUserId(), TenantContext.getUsername(),
                annotation.module(), annotation.action(), target,
                truncate(uri, 255), truncate(ip, 64), truncate(params, 2000),
                success ? 1 : 0, truncate(error, 1000), costMs, LocalDateTime.now());
    }

    private String safeParams(Object[] args) {
        if (args == null || args.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Object arg : args) {
            if (arg == null) {
                continue;
            }
            String name = arg.getClass().getSimpleName();
            // 只记录简单入参的类型与摘要，避免把大对象、密码序列化进日志
            if (arg instanceof CharSequence || arg instanceof Number || arg instanceof Boolean) {
                sb.append(name).append('=').append(arg).append(';');
            } else {
                sb.append(name).append("(object);");
            }
        }
        return sb.toString();
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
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