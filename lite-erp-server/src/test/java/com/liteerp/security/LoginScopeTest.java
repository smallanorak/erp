package com.liteerp.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.liteerp.system.service.TenantProvisionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 登录必须落在正确账套。
 *
 * <p>v1.5.0 把用户名唯一性从全局改成租户内之后，"只按 username 取一条"就可能
 * 把 A 公司的 admin 登进 B 公司。这里用两个同名管理员验证：不写账套直接拒绝，
 * 写了账套才落到对应租户。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class LoginScopeTest {

    private static final String USERNAME = "scope_admin";
    private static final String PASSWORD = "Scope123456";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TenantProvisionService provisionService;

    @BeforeEach
    void setUp() {
        provision("lscope-a");
        provision("lscope-b");
    }

    /** 已存在就跳过（同一 JVM 内多个用例共享内存库） */
    private void provision(String code) {
        try {
            provisionService.provision(code, "登录隔离-" + code, "STANDARD",
                    "测试联系人", "13800000000", USERNAME, PASSWORD);
        } catch (RuntimeException ignore) {
            // 重复开通：说明本用例不是第一次跑，账号已就绪
        }
    }

    @Test
    @DisplayName("同名账号不带账套编码时拒绝登录并提示填写账套")
    void ambiguousUsernameIsRejected() throws Exception {
        JsonNode resp = login(null);
        assertThat(resp.get("code").asInt()).isNotZero();
        assertThat(resp.get("msg").asText()).contains("账套");
    }

    @Test
    @DisplayName("带账套编码登录，落到对应租户")
    void loginWithTenantCodeLandsRightTenant() throws Exception {
        JsonNode a = login("lscope-a");
        assertThat(a.get("code").asInt()).isZero();
        assertThat(a.get("data").get("user").get("tenantCode").asText()).isEqualTo("lscope-a");

        JsonNode b = login("lscope-b");
        assertThat(b.get("code").asInt()).isZero();
        assertThat(b.get("data").get("user").get("tenantCode").asText()).isEqualTo("lscope-b");
    }

    @Test
    @DisplayName("账套编码写错时不泄露账号是否存在")
    void wrongTenantCodeFails() throws Exception {
        JsonNode resp = login("lscope-not-exist");
        assertThat(resp.get("code").asInt()).isNotZero();
        assertThat(resp.get("msg").asText()).isEqualTo("账号或密码错误");
    }

    private JsonNode login(String tenantCode) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("username", USERNAME);
        body.put("password", PASSWORD);
        if (tenantCode != null) {
            body.put("tenantCode", tenantCode);
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = rest.postForEntity("/api/auth/login",
                new HttpEntity<>(body, headers), String.class);
        return mapper.readTree(resp.getBody());
    }
}