package com.liteerp.faq;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.liteerp.common.context.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 智能助手配置：数据库优先、yml 兜底、保存即热生效。
 *
 * <p>为什么不是 {@code @ConfigurationProperties} 一把梭：凭据由 FAQ Platform 控制台签发，
 * 轮换一次就得改一次环境变量并重启，现场根本没法操作。配置落库后，管理员在系统设置页
 * 填完保存，下一个请求就用新凭据——不用重启，也不用登服务器。</p>
 *
 * <p>缓存策略是"每个租户一个快照，写操作清掉该租户"。问答是高频路径，每次都查库
 * 会把"降低远程调用"省下来的资源又花在本地 SQL 上；而配置变更本来就是低频人工操作，
 * 清缓存足够。</p>
 */
@Service
public class FaqConfigService {

    private static final Logger log = LoggerFactory.getLogger(FaqConfigService.class);

    private static final String SELECT_BY_TENANT = """
            SELECT id, tenant_id, enabled, base_url, app_id, app_secret_cipher, title, greeting,
                   timeout_ms, max_attempts, cache_ttl_seconds, rate_limit_per_minute,
                   local_phrase_enabled, degrade_reply, last_test_at, last_test_ok, last_test_message,
                   updated_at
            FROM sys_faq_config
            WHERE tenant_id = ? AND deleted = 0
            ORDER BY id
            LIMIT 1
            """;

    private final JdbcTemplate jdbcTemplate;
    private final FaqSecretCipher cipher;
    private final FaqProperties bootstrap;
    private final Map<Long, FaqConfig> cache = new ConcurrentHashMap<>();

    public FaqConfigService(JdbcTemplate jdbcTemplate, FaqSecretCipher cipher, FaqProperties bootstrap) {
        this.jdbcTemplate = jdbcTemplate;
        this.cipher = cipher;
        this.bootstrap = bootstrap;
    }

    // ==================== 读取 ====================

    /** 当前请求租户的生效配置。 */
    public FaqConfig effective() {
        return effective(currentTenantId());
    }

    public FaqConfig effective(Long tenantId) {
        long id = tenantId == null ? 0L : tenantId;
        return cache.computeIfAbsent(id, this::load);
    }

    /** 配置视图：密钥只回掩码，前端拿不到明文。 */
    public FaqConfigView view() {
        long tenantId = currentTenantId();
        FaqConfig config = effective(tenantId);
        Map<String, Object> row = findRow(tenantId);
        return new FaqConfigView(
                config.enabled(),
                config.baseUrl(),
                config.appId(),
                cipherMask(config.appSecret()),
                !isBlank(config.appSecret()),
                config.title(),
                config.greeting(),
                config.timeoutMs(),
                config.maxAttempts(),
                config.cacheTtlSeconds(),
                config.rateLimitPerMinute(),
                config.localPhraseEnabled(),
                config.degradeReply(),
                config.source().name(),
                row == null ? null : asString(row.get("last_test_message")),
                row == null ? null : asBoolean(row.get("last_test_ok")),
                row == null ? null : asLocalDateTime(row.get("last_test_at")));
    }

    // ==================== 写入 ====================

    @Transactional(rollbackFor = Exception.class)
    public FaqConfigView save(FaqConfigCommand command, Long userId) {
        long tenantId = currentTenantId();
        Map<String, Object> existing = findRow(tenantId);
        String secretCipher = null;
        if (!isBlank(command.appSecret())) {
            secretCipher = cipher.encrypt(command.appSecret().trim());
        } else if (existing != null) {
            // 留空表示"不改密钥"：管理员改个标题不该被迫重新粘贴一次 secret
            secretCipher = asString(existing.get("app_secret_cipher"));
        }
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            jdbcTemplate.update("""
                    INSERT INTO sys_faq_config (id, tenant_id, enabled, base_url, app_id, app_secret_cipher,
                        title, greeting, timeout_ms, max_attempts, cache_ttl_seconds, rate_limit_per_minute,
                        local_phrase_enabled, degrade_reply, created_at, updated_at, created_by, updated_by, deleted)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                    """,
                    IdWorker.getId(), tenantId, command.enabled() ? 1 : 0, trim(command.baseUrl()),
                    trim(command.appId()), secretCipher, trim(command.title()), trim(command.greeting()),
                    positive(command.timeoutMs(), FaqConfig.DEFAULT_TIMEOUT_MS),
                    positive(command.maxAttempts(), FaqConfig.DEFAULT_MAX_ATTEMPTS),
                    nonNegative(command.cacheTtlSeconds(), FaqConfig.DEFAULT_CACHE_TTL_SECONDS),
                    nonNegative(command.rateLimitPerMinute(), FaqConfig.DEFAULT_RATE_LIMIT_PER_MINUTE),
                    command.localPhraseEnabled() ? 1 : 0, trim(command.degradeReply()),
                    Timestamp.valueOf(now), Timestamp.valueOf(now), userId, userId);
        } else {
            jdbcTemplate.update("""
                    UPDATE sys_faq_config SET enabled = ?, base_url = ?, app_id = ?, app_secret_cipher = ?,
                        title = ?, greeting = ?, timeout_ms = ?, max_attempts = ?, cache_ttl_seconds = ?,
                        rate_limit_per_minute = ?, local_phrase_enabled = ?, degrade_reply = ?,
                        updated_at = ?, updated_by = ?
                    WHERE id = ? AND tenant_id = ?
                    """,
                    command.enabled() ? 1 : 0, trim(command.baseUrl()), trim(command.appId()), secretCipher,
                    trim(command.title()), trim(command.greeting()),
                    positive(command.timeoutMs(), FaqConfig.DEFAULT_TIMEOUT_MS),
                    positive(command.maxAttempts(), FaqConfig.DEFAULT_MAX_ATTEMPTS),
                    nonNegative(command.cacheTtlSeconds(), FaqConfig.DEFAULT_CACHE_TTL_SECONDS),
                    nonNegative(command.rateLimitPerMinute(), FaqConfig.DEFAULT_RATE_LIMIT_PER_MINUTE),
                    command.localPhraseEnabled() ? 1 : 0, trim(command.degradeReply()),
                    Timestamp.valueOf(now), userId, existing.get("id"), tenantId);
        }
        cache.remove(tenantId);
        log.info("[faq] 接入配置已更新 tenant={} enabled={} source=DB by user={}",
                tenantId, command.enabled(), userId);
        return view();
    }

    /** 记录一次连通性测试结果，供页面回显"上次测试：成功/失败 + 原因"。 */
    public void recordTestResult(boolean ok, String message) {
        long tenantId = currentTenantId();
        if (findRow(tenantId) == null) {
            return;
        }
        jdbcTemplate.update(
                "UPDATE sys_faq_config SET last_test_at = ?, last_test_ok = ?, last_test_message = ? WHERE tenant_id = ? AND deleted = 0",
                Timestamp.valueOf(LocalDateTime.now()), ok ? 1 : 0, abbreviate(message), tenantId);
    }

    /** 配置变更后清缓存（话术、缓存 TTL 变更也走这里）。 */
    public void evict(Long tenantId) {
        if (tenantId != null) {
            cache.remove(tenantId);
        }
    }

    // ==================== 内部 ====================

    private FaqConfig load(Long tenantId) {
        Map<String, Object> row = findRow(tenantId);
        if (row == null) {
            // 老环境升级路径：库里有 yml 凭据就先用，页面保存一次就切到 DB
            return bootstrap.toConfig();
        }
        String secret = cipher.decrypt(asString(row.get("app_secret_cipher")));
        return new FaqConfig(
                asBoolean(row.get("enabled")),
                asString(row.get("base_url")),
                asString(row.get("app_id")),
                secret,
                asString(row.get("title")),
                asString(row.get("greeting")),
                asInt(row.get("timeout_ms"), FaqConfig.DEFAULT_TIMEOUT_MS),
                asInt(row.get("max_attempts"), FaqConfig.DEFAULT_MAX_ATTEMPTS),
                asInt(row.get("cache_ttl_seconds"), FaqConfig.DEFAULT_CACHE_TTL_SECONDS),
                asInt(row.get("rate_limit_per_minute"), FaqConfig.DEFAULT_RATE_LIMIT_PER_MINUTE),
                row.get("local_phrase_enabled") == null || asBoolean(row.get("local_phrase_enabled")),
                asString(row.get("degrade_reply")),
                FaqConfig.Source.DB);
    }

    private Map<String, Object> findRow(Long tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(SELECT_BY_TENANT, tenantId == null ? 0L : tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static long currentTenantId() {
        Long tenantId = TenantContext.getTenantId();
        return tenantId == null ? 0L : tenantId;
    }

    private static String cipherMask(String secret) {
        return FaqSecretCipher.mask(secret);
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static int nonNegative(Integer value, int fallback) {
        return value == null || value < 0 ? fallback : value;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean asBoolean(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static int asInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static LocalDateTime asLocalDateTime(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        return null;
    }

    private static String abbreviate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= 200 ? message : message.substring(0, 200) + "…";
    }
}