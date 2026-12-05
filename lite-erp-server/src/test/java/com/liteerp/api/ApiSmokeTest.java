package com.liteerp.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 应用装配与安全链路测试。
 *
 * <p>验证三件事：服务能起来（Flyway 迁移全通过）、健康检查可用、
 * 未带令牌访问业务接口返回 401、默认管理员可以登录。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiSmokeTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("健康检查返回 200")
    void health() {
        ResponseEntity<String> response = rest.getForEntity("/actuator/health", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("UP");
    }

    @Test
    @DisplayName("未带令牌访问业务接口返回 401")
    void unauthorized() {
        ResponseEntity<String> response = rest.getForEntity("/api/md/materials/list", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("默认管理员可登录并拿到令牌")
    void login() {
        ResponseEntity<Map> response = rest.postForEntity("/api/auth/login",
                Map.of("username", "admin", "password", "admin123"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("code")).isEqualTo(0);
        Map<?, ?> data = (Map<?, ?>) response.getBody().get("data");
        assertThat(data).isNotNull();
        assertThat(String.valueOf(data.get("token"))).isNotBlank();
    }
}