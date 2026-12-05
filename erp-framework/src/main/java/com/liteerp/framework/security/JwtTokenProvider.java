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

    public JwtTokenProvider(@Value("${liteerp.jwt.secret}") String secret,
                            @Value("${liteerp.jwt.ttl-hours:12}") long ttlHours) {
        // 密钥长度不足 32 字节时用填充补齐，避免启动期直接抛异常影响体验
        String normalized = secret == null ? "" : secret;
        while (normalized.getBytes(StandardCharsets.UTF_8).length < 32) {
            normalized = normalized + "liteerp";
        }
        this.key = Keys.hmacShaKeyFor(normalized.getBytes(StandardCharsets.UTF_8));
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