package com.liteerp.faq;

import java.time.LocalDateTime;

/**
 * 配置回显视图。密钥只给掩码，明文永不出后端。
 *
 * @param enabled             是否启用远程问答
 * @param baseUrl             FAQ Platform 地址
 * @param appId               平台签发的 appId
 * @param appSecretMasked     密钥掩码，如 {@code ****a1b2}
 * @param hasSecret           是否已保存密钥（留空保存时前端据此提示"沿用原密钥"）
 * @param title               助手标题
 * @param greeting            欢迎语
 * @param timeoutMs           单次远程超时
 * @param maxAttempts         远程重试次数
 * @param cacheTtlSeconds     答案缓存 TTL
 * @param rateLimitPerMinute  单用户每分钟上限
 * @param localPhraseEnabled  是否启用本地话术
 * @param degradeReply        兜底话术
 * @param source              配置来源：DB / YML / NONE
 * @param lastTestMessage     上次连通性测试结论
 * @param lastTestOk          上次连通性测试是否成功
 * @param lastTestAt          上次连通性测试时间
 */
public record FaqConfigView(
        boolean enabled,
        String baseUrl,
        String appId,
        String appSecretMasked,
        boolean hasSecret,
        String title,
        String greeting,
        int timeoutMs,
        int maxAttempts,
        int cacheTtlSeconds,
        int rateLimitPerMinute,
        boolean localPhraseEnabled,
        String degradeReply,
        String source,
        String lastTestMessage,
        Boolean lastTestOk,
        LocalDateTime lastTestAt) {}