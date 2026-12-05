package com.liteerp.faq;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LiteERP 接入 FAQ Platform 的配置。
 *
 * <p>AppSecret 只存在于后端：前端只访问 LiteERP 的同源代理 {@code /api/faq/**}，
 * 由后端完成 HMAC-SHA256 签名并转发，前端接触不到密钥。</p>
 *
 * @param baseUrl     FAQ Platform 服务地址，不含尾部斜杠
 * @param appId       接入应用标识（FAQ Platform 平台端签发）
 * @param appSecret   签名密钥
 * @param title       悬浮栏标题
 * @param greeting    会话首条欢迎语
 * @param timeoutMs   单次请求超时（毫秒）
 * @param maxAttempts 最多尝试次数（含首次）
 */
@ConfigurationProperties(prefix = "liteerp.faq")
public record FaqProperties(
        boolean enabled,
        String baseUrl,
        String appId,
        String appSecret,
        String title,
        String greeting,
        int timeoutMs,
        int maxAttempts) {

    public FaqProperties {
        baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "http://localhost:8080" : baseUrl.trim();
        title = (title == null || title.isBlank()) ? "智能助手" : title;
        greeting = (greeting == null || greeting.isBlank())
                ? "你好，我是 LiteERP 智能助手，请问有什么可以帮你？" : greeting;
        timeoutMs = timeoutMs <= 0 ? 8000 : timeoutMs;
        maxAttempts = maxAttempts <= 0 ? 2 : maxAttempts;
    }

    /** 是否具备发起问答的完整凭据。 */
    public boolean configured() {
        return enabled && appId != null && !appId.isBlank() && appSecret != null && !appSecret.isBlank();
    }
}
