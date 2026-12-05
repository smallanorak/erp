package com.liteerp.framework.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

/**
 * JWT 签发与解析。无状态，不落库，登出靠前端丢弃 + 短有效期。
 */
@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final Duration ttl;

    public JwtTokenProvider(@Value("${liteerp.jwt.secret:}") String secret,
                            @Value("${liteerp.jwt.ttl-hours:12}") long ttlHours) {
        // 不补默认值：密钥不合规必须启动失败。以前"太短就自动补齐"的做法，
        // 等于生产忘配也能起来，任何人可以拿仓库里的默认串自签 token 冒充任意租户。
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "未配置 JWT 密钥。请设置环境变量 LITEERP_JWT_SECRET（至少 32 字节随机串），"
                            + "可用 `openssl rand -base64 48` 生成");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException(
                    "JWT 密钥长度不足：当前 " + bytes.length + " 字节，至少需要 32 字节。"
                            + "请重新生成 LITEERP_JWT_SECRET（可用 `openssl rand -base64 48`）");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.ttl = Duration.ofHours(ttlHours);
    }

    public String create(LoginUser user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(user.getUserId()))
                .claim("tenantId", user.getTenantId())
                .claim("tenantCode", user.getTenantCode())
                .claim("username", user.getUsername())
                .claim("realName", user.getRealName())
                .claim("roles", user.getRoles())
                .claim("perms", user.getPermissions())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key)
                .compact();
    }

    @SuppressWarnings("unchecked")
    public LoginUser parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token).getPayload();
        LoginUser user = new LoginUser();
        user.setUserId(Long.valueOf(claims.getSubject()));
        user.setTenantId(claims.get("tenantId", Long.class));
        user.setTenantCode(claims.get("tenantCode", String.class));
        user.setUsername(claims.get("username", String.class));
        user.setRealName(claims.get("realName", String.class));
        user.setRoles((List<String>) claims.get("roles", List.class));
        user.setPermissions((List<String>) claims.get("perms", List.class));
        return user;
    }

    public long ttlSeconds() {
        return ttl.getSeconds();
    }
}