package com.liteerp.faq;

/**
 * 当前租户实际生效的智能助手配置。
 *
 * <p>这是运行时快照，不是配置表实体：数据库行、yml 兜底、内置默认值三者在
 * {@link FaqConfigService} 里合并成一个不可变对象，问答链路只认它。
 * 这样"配置从哪来"对业务代码完全透明，切换数据源不用改调用方。</p>
 *
 * @param enabled             总开关；关闭后问答一律走本地降级
 * @param baseUrl             FAQ Platform 地址，不含尾部斜杠
 * @param appId               平台签发的接入标识
 * @param appSecret           平台签发的密钥，仅在内存中使用
 * @param title               助手标题
 * @param greeting            会话首条欢迎语
 * @param timeoutMs           单次远程请求超时
 * @param maxAttempts         远程失败重试次数（含首次）
 * @param cacheTtlSeconds     答案缓存 TTL，0 表示不缓存
 * @param rateLimitPerMinute  单用户每分钟可发起的远程问答次数，0 表示不限
 * @param localPhraseEnabled  是否启用本地话术库
 * @param degradeReply        远程不可用时的兜底话术
 * @param source              配置来源：DB / YML / NONE
 */
public record FaqConfig(
        boolean enabled,
        String baseUrl,
        String appId,
        String appSecret,
        String title,
        String greeting,
        int timeoutMs,
        int maxAttempts,
        int cacheTtlSeconds,
        int rateLimitPerMinute,
        boolean localPhraseEnabled,
        String degradeReply,
        Source source) {

    /** 配置来源，前端展示用：运维一眼能看出"这次生效的是数据库还是环境变量"。 */
    public enum Source {
        DB, YML, NONE
    }

    public static final String DEFAULT_TITLE = "智能助手";
    public static final String DEFAULT_GREETING = "你好，我是 LiteERP 智能助手，请问有什么可以帮你？";
    public static final String DEFAULT_DEGRADE_REPLY =
            "智能助手这会儿连不上，我先按常见问题给你兜底。急的话可以到「系统设置」里联系管理员，"
                    + "或者用右上角「意见反馈」留言，我们会尽快回复。";
    public static final int DEFAULT_TIMEOUT_MS = 8000;
    public static final int DEFAULT_MAX_ATTEMPTS = 2;
    public static final int DEFAULT_CACHE_TTL_SECONDS = 600;
    public static final int DEFAULT_RATE_LIMIT_PER_MINUTE = 20;

    public FaqConfig {
        baseUrl = trimTrailingSlash(baseUrl);
        title = blankTo(title, DEFAULT_TITLE);
        greeting = blankTo(greeting, DEFAULT_GREETING);
        degradeReply = blankTo(degradeReply, DEFAULT_DEGRADE_REPLY);
        timeoutMs = timeoutMs <= 0 ? DEFAULT_TIMEOUT_MS : timeoutMs;
        maxAttempts = maxAttempts <= 0 ? DEFAULT_MAX_ATTEMPTS : maxAttempts;
        cacheTtlSeconds = Math.max(0, cacheTtlSeconds);
        rateLimitPerMinute = Math.max(0, rateLimitPerMinute);
        source = source == null ? Source.NONE : source;
    }

    /** 是否具备发起远程问答的完整条件。 */
    public boolean remoteReady() {
        return enabled && !isBlank(baseUrl) && !isBlank(appId) && !isBlank(appSecret);
    }

    /** 完全不可用：没凭据也没开本地话术。 */
    public boolean dead() {
        return !remoteReady() && !localPhraseEnabled;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String blankTo(String value, String fallback) {
        return isBlank(value) ? fallback : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}