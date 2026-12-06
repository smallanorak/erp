package com.liteerp.faq;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 保存智能助手接入配置的请求体。
 *
 * @param enabled             是否启用远程问答
 * @param baseUrl             FAQ Platform 地址
 * @param appId               平台签发的 appId
 * @param appSecret           平台签发的 appSecret；留空表示沿用已保存的密钥
 * @param title               助手标题
 * @param greeting            欢迎语
 * @param timeoutMs           单次远程超时（毫秒）
 * @param maxAttempts         远程重试次数
 * @param cacheTtlSeconds     答案缓存 TTL（秒），0 表示不缓存
 * @param rateLimitPerMinute  单用户每分钟远程问答上限，0 表示不限
 * @param localPhraseEnabled  是否启用本地话术
 * @param degradeReply        远程不可用时的兜底话术
 */
public record FaqConfigCommand(
        boolean enabled,
        @Size(max = 255, message = "服务地址不能超过 255 字") String baseUrl,
        @Size(max = 64, message = "appId 不能超过 64 字") String appId,
        @Size(max = 128, message = "appSecret 不能超过 128 字") String appSecret,
        @Size(max = 64, message = "标题不能超过 64 字") String title,
        @Size(max = 255, message = "欢迎语不能超过 255 字") String greeting,
        @Min(value = 1000, message = "超时不能小于 1000 毫秒") @Max(value = 60000, message = "超时不能超过 60000 毫秒")
        Integer timeoutMs,
        @Min(value = 1, message = "重试次数至少 1") @Max(value = 3, message = "重试次数最多 3")
        Integer maxAttempts,
        @Min(value = 0, message = "缓存 TTL 不能为负") @Max(value = 86400, message = "缓存 TTL 不能超过 24 小时")
        Integer cacheTtlSeconds,
        @Min(value = 0, message = "限流阈值不能为负") @Max(value = 600, message = "限流阈值不能超过 600")
        Integer rateLimitPerMinute,
        boolean localPhraseEnabled,
        @Size(max = 500, message = "兜底话术不能超过 500 字") String degradeReply) {}