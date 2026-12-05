package com.liteerp.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 主键精度回归。
 *
 * <p>雪花 ID 是 19 位，浏览器 {@code JSON.parse} 会改写末位。v1.5.0 之前接口按
 * JSON number 下发，导致"编辑保存报编码已存在、删除 404"。
 * 这个用例锁死三件事：id 必须是字符串、按该 id 能查回自己、按该 id 能改能删。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class IdPrecisionTest {

    private static final String CODE = "ID-PREC-001";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper mapper;

    private String token;

    @BeforeEach
    void login() throws Exception {
        Map<String, Object> body = Map.of("username", "admin", "password", "admin123");
        ResponseEntity<String> resp = rest.postForEntity("/api/auth/login", json(body), String.class);
        JsonNode root = mapper.readTree(resp.getBody());
        assertThat(root.get("code").asInt()).isZero();
        token = root.get("data").get("token").asText();
    }

    @Test
    @DisplayName("雪花 ID 以字符串下发，按该 ID 查询、修改、删除全部命中")
    void snowflakeIdRoundTrip() throws Exception {
        cleanup();

        Map<String, Object> create = new HashMap<>();
        create.put("code", CODE);
        create.put("name", "精度测试物料");
        create.put("baseUnit", "个");
        assertThat(call(HttpMethod.POST, "/api/md/materials", create).get("code").asInt()).isZero();

        String listRaw = call(HttpMethod.GET, "/api/md/materials?page=1&size=50&keyword=" + CODE, null)
                .toString();
        // 关键断言：19 位 ID 必须带引号，否则前端一定丢精度
        assertThat(listRaw).containsPattern("\"id\":\"\\d{17,19}\"");

        JsonNode record = findOne();
        String id = record.get("id").asText();
        assertThat(id).hasSizeGreaterThan(15);

        JsonNode detail = call(HttpMethod.GET, "/api/md/materials/" + id, null);
        assertThat(detail.get("code").asInt()).isZero();
        assertThat(detail.get("data").get("id").asText()).isEqualTo(id);

        Map<String, Object> update = new HashMap<>(create);
        update.put("id", id);
        update.put("name", "精度测试物料-已改");
        assertThat(call(HttpMethod.POST, "/api/md/materials", update).get("code").asInt()).isZero();

        JsonNode afterUpdate = findOne();
        assertThat(afterUpdate.get("name").asText()).isEqualTo("精度测试物料-已改");
        assertThat(afterUpdate.get("id").asText()).isEqualTo(id);
        // 同一编码只能有一条：说明确实是 update 而不是"查不到就 insert"
        long sameCode = call(HttpMethod.GET, "/api/md/materials?page=1&size=50&keyword=" + CODE, null)
                .get("data").get("total").asLong();
        assertThat(sameCode).isEqualTo(1);

        assertThat(call(HttpMethod.DELETE, "/api/md/materials/" + id, null).get("code").asInt()).isZero();
        assertThat(call(HttpMethod.GET, "/api/md/materials?page=1&size=50&keyword=" + CODE, null)
                .get("data").get("total").asLong()).isZero();

        // 删掉之后同一个编码必须能重建：逻辑删除若只置 deleted，唯一索引还被占着，
        // 用户会看到"编码已存在"但列表里找不到这条数据
        assertThat(call(HttpMethod.POST, "/api/md/materials", create).get("code").asInt()).isZero();
        assertThat(call(HttpMethod.GET, "/api/md/materials?page=1&size=50&keyword=" + CODE, null)
                .get("data").get("total").asLong()).isEqualTo(1);
        cleanup();
    }

    private JsonNode findOne() {
        JsonNode page = call(HttpMethod.GET, "/api/md/materials?page=1&size=50&keyword=" + CODE, null);
        return page.get("data").get("records").get(0);
    }

    private void cleanup() {
        JsonNode page = call(HttpMethod.GET, "/api/md/materials?page=1&size=50&keyword=" + CODE, null);
        for (JsonNode item : page.get("data").get("records")) {
            call(HttpMethod.DELETE, "/api/md/materials/" + item.get("id").asText(), null);
        }
    }

    private JsonNode call(HttpMethod method, String url, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        ResponseEntity<String> resp = rest.exchange(url, method, entity, String.class);
        try {
            return mapper.readTree(resp.getBody());
        } catch (Exception e) {
            throw new IllegalStateException("响应不是 JSON：" + resp.getBody(), e);
        }
    }

    private HttpEntity<Object> json(Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(body, headers);
    }
}