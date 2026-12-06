package com.liteerp.faq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * FAQ 接入装配。
 *
 * <p>和以前最大的区别：这里不再按 {@code liteerp.faq.enabled} 决定要不要注册 Bean。
 * 接入开关已经搬到数据库（{@code sys_faq_config.enabled}），Bean 常驻，运行期由
 * {@link FaqConfigService} 决定走远程、走本地还是降级。这样做的好处是"关掉助手"不用重启：
 * 管理员在页面上关一下，下一个请求就生效。</p>
 *
 * <p>{@link FaqGuard} 与问答接口同生共死：接口在，护栏就在，不允许出现"开了问答没开护栏"的状态。</p>
 */
@Configuration
@EnableConfigurationProperties({FaqProperties.class, FaqGuardProperties.class})
public class FaqAutoConfiguration {

    @Bean
    public FaqClient faqClient(ObjectMapper objectMapper) {
        return new FaqClient(objectMapper);
    }

    @Bean
    public FaqGuard faqGuard(FaqGuardProperties properties) {
        return new FaqGuard(properties);
    }

    /**
     * AppSecret 落库加密器。
     *
     * <p>根密钥优先取 {@code liteerp.faq.secret-key}（环境变量 LITEERP_FAQ_SECRET_KEY，
     * 64 位十六进制），没配就按 JWT secret 派生——老环境升级时不用先加一个新变量，
     * 但一旦开始写密文就必须固定下来，否则重启后解不开。</p>
     */
    @Bean
    public FaqSecretCipher faqSecretCipher(FaqProperties properties,
                                           @Value("${liteerp.jwt.secret:}") String jwtSecret) {
        return new FaqSecretCipher(properties.secretKey(), jwtSecret);
    }
}