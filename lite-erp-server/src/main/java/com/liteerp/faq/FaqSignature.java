package com.liteerp.faq;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * FAQ Platform 开放接口签名工具。
 *
 * <p>签名串固定六段：{@code appId \n method \n path \n timestamp \n nonce \n body}，
 * 使用 HMAC-SHA256，输出小写十六进制。与 FAQ Platform 侧
 * {@code com.faqplatform.openapi.support.SignatureVerifier} 保持一致。</p>
 */
public final class FaqSignature {

    private static final String ALGORITHM = "HmacSHA256";

    private FaqSignature() {}

    public static String sign(String appId, String appSecret, String method, String path,
                              String timestamp, String nonce, String body) {
        String content = appId + "\n"
                + (method == null ? "" : method) + "\n"
                + (path == null ? "" : path) + "\n"
                + timestamp + "\n"
                + nonce + "\n"
                + (body == null ? "" : body);
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("FAQ 签名计算失败", ex);
        }
    }
}
