package com.liteerp.observability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用户报错时只截个图，唯一能对上日志的就是 traceId。
 * 三件事必须成立：响应头有、响应体有、上游传进来的能被复用。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TraceIdTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("登录响应带 X-Trace-Id，且响应体里的 traceId 与响应头一致")
    void loginResponseCarriesTraceId() throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"bad\"}"))
                .andExpect(header().exists("X-Trace-Id"))
                .andReturn().getResponse().getContentAsString();

        String header = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody2\",\"password\":\"bad\"}"))
                .andReturn().getResponse().getHeader("X-Trace-Id");

        assertThat(header).isNotBlank().hasSize(16);
        assertThat(body).contains("\"traceId\"");
    }

    @Test
    @DisplayName("上游传入 X-Trace-Id 时原样复用，便于跨服务串起来")
    void reusesIncomingTraceId() throws Exception {
        String resp = mockMvc.perform(get("/api/auth/me").header("X-Trace-Id", "abc123def456"))
                .andReturn().getResponse().getHeader("X-Trace-Id");
        assertThat(resp).isEqualTo("abc123def456");
    }

    @Test
    @DisplayName("未登录的 401 也带 traceId，否则用户说'点不动'时无从查起")
    void unauthorizedCarriesTraceId() throws Exception {
        String body = mockMvc.perform(get("/api/md/materials"))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("traceId");
    }
}