package com.liteerp.faq;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AppSecret 落库加密：AES-256-GCM。
 *
 * <p>为什么必须加密：{@code sys_faq_config} 会进备份包、进只读副本、进开发同学的本机库，
 * appSecret 是直接换远程额度的凭据，明文躺在表里等于把接入权一起复制出去。</p>
 *
 * <p>为什么是 GCM 而不是 AES/CBC + HMAC：GCM 自带完整性校验，库里的密文被改一个字节
 * 会在解密时报错，而不是解出一段乱码当成密钥去签名——后者只会表现成"问答一直 401"，
 * 排查成本高得多。</p>
 *
 * <p>密文格式：{@code v1:base64(iv(12) + ciphertext(含 16 字节 tag))}。版本前缀留给
 * 将来换算法时平滑迁移，解析时按前缀分流。</p>
 */
public class FaqSecretCipher {

    private static final Logger log = LoggerFactory.getLogger(FaqSecretCipher.class);

    private static final String PREFIX = "v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    /** 派生密钥用的固定盐：同一份种子在不同机器上派生出同一把钥匙。 */
    private static final String DERIVE_SALT = "liteerp-faq-app-secret";

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    /**
     * @param configuredKey 显式配置的密钥：64 位十六进制或 32 字节 Base64；空表示没配
     * @param fallbackSeed  兜底种子（一般是 JWT secret），两者都没有时启动期随机生成
     */
    public FaqSecretCipher(String configuredKey, String fallbackSeed) {
        this.key = resolveKey(configuredKey, fallbackSeed);
    }

    /** 密文是否为本工具产出（带版本前缀）。 */
    public static boolean looksEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] packed = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, packed, 0, iv.length);
            System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(packed);
        } catch (Exception ex) {
            throw new IllegalStateException("AppSecret 加密失败", ex);
        }
    }

    /**
     * 解密；解不开返回 null 并记 WARN。
     *
     * <p>不抛异常是刻意的：密钥换了之后旧密文必然解不开，这时候正确行为是
     * "认为没配凭据、走本地降级"，而不是让整个问答接口 500。</p>
     */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        if (!looksEncrypted(stored)) {
            // 兼容手工写库的明文行：读得出来就先用，保存一次即自动转密文
            return stored;
        }
        try {
            byte[] packed = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (packed.length <= IV_LENGTH) {
                return null;
            }
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(packed, 0, iv, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(packed, IV_LENGTH, packed.length - IV_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            log.warn("[faq] AppSecret 解密失败，按未配置处理：{}", ex.getClass().getSimpleName());
            return null;
        }
    }

    /** 掩码：只留末 4 位，长度不足 8 时整体打码。 */
    public static String mask(String secret) {
        if (secret == null || secret.isBlank()) {
            return "";
        }
        if (secret.length() < 8) {
            return "****";
        }
        return "****" + secret.substring(secret.length() - 4);
    }

    private static SecretKey resolveKey(String configuredKey, String fallbackSeed) {
        if (configuredKey != null && !configuredKey.isBlank()) {
            String value = configuredKey.trim();
            byte[] raw = value.matches("[0-9a-fA-F]{64}")
                    ? hexToBytes(value)
                    : tryBase64(value);
            if (raw != null && raw.length == 32) {
                return new SecretKeySpec(raw, "AES");
            }
            log.warn("[faq] liteerp.faq.secret-key 长度不对（需 64 位十六进制或 32 字节 Base64），改用派生密钥");
        }
        if (fallbackSeed != null && !fallbackSeed.isBlank()) {
            return new SecretKeySpec(derive(fallbackSeed), "AES");
        }
        log.warn("[faq] 未配置 LITEERP_FAQ_SECRET_KEY 且无 JWT 密钥可派生，本次启动使用随机密钥：重启后旧密文将解不开");
        byte[] randomKey = new byte[32];
        new SecureRandom().nextBytes(randomKey);
        return new SecretKeySpec(randomKey, "AES");
    }

    private static byte[] derive(String seed) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest((DERIVE_SALT + "|" + seed).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("派生 AppSecret 加密密钥失败", ex);
        }
    }

    private static byte[] hexToBytes(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    private static byte[] tryBase64(String value) {
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}