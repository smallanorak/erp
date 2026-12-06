package com.liteerp.framework.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 旧 token 里的权限快照必须被回源刷新覆盖，否则发版补的权限码对老会话永远不生效。
 */
class JwtAuthFilterTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    void 旧token按数据库最新权限放行() throws Exception {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, 12);
        String token = provider.create(new LoginUser(1L, 1L, "demo", "sales01", "王销售",
                List.of("SALES"), List.of("sal:order")));

        AuthorityRefresher refresher = (tenantId, userId) ->
                new AuthorityRefresher.Result(List.of("SALES", "DEPT_MANAGER"),
                        List.of("sal:order", "sys:employee"));

        JwtAuthFilter filter = new JwtAuthFilter(provider, providerOf(refresher));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/employees");
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        assertThat(authorities).contains("sys:employee", "ROLE_DEPT_MANAGER");
        SecurityContextHolder.clearContext();
    }

    @Test
    void 账号停用后旧token直接拒绝() throws Exception {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, 12);
        String token = provider.create(new LoginUser(2L, 1L, "demo", "sales02", "李销售",
                List.of("SALES"), List.of("sal:order")));

        JwtAuthFilter filter = new JwtAuthFilter(provider, providerOf((tenantId, userId) -> null));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/employees");
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private static org.springframework.beans.factory.ObjectProvider<AuthorityRefresher> providerOf(
            AuthorityRefresher refresher) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("refresher", refresher);
        return factory.getBeanProvider(AuthorityRefresher.class);
    }
}