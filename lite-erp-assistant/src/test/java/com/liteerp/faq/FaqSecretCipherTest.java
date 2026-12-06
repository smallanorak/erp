package com.liteerp.faq;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** AppSecret 落库加密：往返、掩码、换密钥后的容错。 */
class FaqSecretCipherTest {

    private static final String KEY = "5b9526d3cc80e23b07145a668b5d7f355b4593eb8f94c22f78c059f7cce5884e";

    @Test
    void 加密后可解回原文且不带明文片段() {
        FaqSecretCipher cipher = new FaqSecretCipher(KEY, "");
        String secret = "PRqFeYsUsv4HFdoTHtkjocNnXZ8vR_lYj9NvYqLJNFA";

        String stored = cipher.encrypt(secret);

        assertTrue(FaqSecretCipher.looksEncrypted(stored));
        assertFalse(stored.contains(secret));
        assertEquals(secret, cipher.decrypt(stored));
    }

    @Test
    void 同一明文两次加密结果不同_IV随机() {
        FaqSecretCipher cipher = new FaqSecretCipher(KEY, "");
        assertFalse(cipher.encrypt("abc").equals(cipher.encrypt("abc")));
    }

    @Test
    void 换密钥解不出来时返回空而不是抛异常() {
        String stored = new FaqSecretCipher(KEY, "").encrypt("secret-value");
        FaqSecretCipher other = new FaqSecretCipher("a".repeat(64), "");
        assertNull(other.decrypt(stored));
    }

    @Test
    void 手工写入的明文行仍可读出_保存一次即转密文() {
        FaqSecretCipher cipher = new FaqSecretCipher(KEY, "");
        assertEquals("legacy-secret", cipher.decrypt("legacy-secret"));
    }

    @Test
    void 没有显式密钥时按种子派生_同种子可互解() {
        FaqSecretCipher a = new FaqSecretCipher("", "jwt-secret-for-test");
        FaqSecretCipher b = new FaqSecretCipher("", "jwt-secret-for-test");
        assertEquals("same", b.decrypt(a.encrypt("same")));
    }

    @Test
    void 掩码只留末四位() {
        assertEquals("****JNFA", FaqSecretCipher.mask("PRqFeYsUsv4HFdoTHtkjocNnXZ8vR_lYj9NvYqLJNFA"));
        assertEquals("****", FaqSecretCipher.mask("short"));
        assertEquals("", FaqSecretCipher.mask(null));
    }

    @Test
    void 内置话术能命中采购订单提问() {
        var match = FaqLocalPhraseService.matchIn(List.of(), "采购订单在哪里新建？");
        assertTrue(match.isPresent());
        assertEquals("新增采购订单", match.get().title());
    }
}