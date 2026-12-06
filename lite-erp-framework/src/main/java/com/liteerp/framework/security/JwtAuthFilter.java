package com.liteerp.framework.security;

import com.liteerp.common.context.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JWT 认证过滤器：解析 token → 写入 SecurityContext 与 TenantContext。
 *
 * <p>token 里的角色与权限码是登录那一刻的快照。改完角色权限、或发版补了新的权限码之后，
 * 旧 token 仍然只认旧集合，表现为"权限给了还是 403"。所以这里按 userId 重新取一次
 * （{@link AuthorityRefresher}），缓存 {@value #CACHE_TTL_MS} 毫秒，兼得实时性与查询次数。</p>
 */
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    /** 权限缓存时长：太短等于每请求一次查询，太长改权限要等太久 */
    private static final long CACHE_TTL_MS = 60_000L;

    private final JwtTokenProvider tokenProvider;
    private final ObjectProvider<AuthorityRefresher> refresherProvider;
    private final Map<Long, CachedAuthority> cache = new ConcurrentHashMap<>();

    public JwtAuthFilter(JwtTokenProvider tokenProvider, ObjectProvider<AuthorityRefresher> refresherProvider) {
        this.tokenProvider = tokenProvider;
        this.refresherProvider = refresherProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                LoginUser user = tokenProvider.parse(token);
                List<String> roles = user.getRoles();
                List<String> permissions = user.getPermissions();

                AuthorityRefresher refresher = refresherProvider.getIfAvailable();
                if (refresher != null) {
                    CachedAuthority fresh = cached(user.getUserId(), user.getTenantId(), refresher);
                    if (fresh != null) {
                        if (fresh.missing) {
                            // 账号被删/停用：旧 token 不该继续通行
                            writeJson(response, 401, "账号已停用或不存在");
                            return;
                        }
                        roles = fresh.roles;
                        permissions = fresh.permissions;
                    }
                }

                // 角色加 ROLE_ 前缀（hasRole 用），权限码原样（hasAuthority 用）
                List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                if (roles != null) {
                    roles.forEach(r -> authorities.add(new SimpleGrantedAuthority("ROLE_" + r)));
                }
                if (permissions != null) {
                    permissions.forEach(p -> authorities.add(new SimpleGrantedAuthority(p)));
                }
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(user, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(auth);
                TenantContext.set(user.getTenantId(), user.getUserId(), user.getUsername());
            } catch (Exception e) {
                log.debug("token 解析失败: {}", e.getMessage());
                SecurityContextHolder.clearContext();
            }
        }
        try {
            chain.doFilter(request, response);
        } finally {
            // 线程复用场景下必须清理，否则会串租户
            TenantContext.clear();
        }
    }

    /** 取缓存里的权限；过期或换租户时回源。回源异常不影响本次请求，退回 token 里的快照。 */
    private CachedAuthority cached(Long userId, Long tenantId, AuthorityRefresher refresher) {
        CachedAuthority hit = cache.get(userId);
        long now = System.currentTimeMillis();
        if (hit != null && hit.tenantId.equals(tenantId) && now - hit.loadedAt < CACHE_TTL_MS) {
            return hit;
        }
        try {
            AuthorityRefresher.Result result = refresher.load(tenantId, userId);
            CachedAuthority entry = result == null
                    ? new CachedAuthority(tenantId, null, null, now, true)
                    : new CachedAuthority(tenantId, result.roles(), result.permissions(), now, false);
            cache.put(userId, entry);
            return entry;
        } catch (Exception e) {
            log.warn("刷新权限失败，沿用 token 内快照：userId={}, {}", userId, e.getMessage());
            return null;
        }
    }

    private static void writeJson(HttpServletResponse response, int code, String msg) throws IOException {
        response.setStatus(code);
        response.setContentType("application/json;charset=UTF-8");
        String traceId = com.liteerp.common.context.TraceContext.get();
        String suffix = traceId == null ? "" : ",\"traceId\":\"" + traceId + "\"";
        response.getWriter().write("{\"code\":" + code + ",\"msg\":\"" + msg + "\",\"data\":null" + suffix + "}");
    }

    private record CachedAuthority(Long tenantId, List<String> roles, List<String> permissions,
                                   long loadedAt, boolean missing) {
    }
}