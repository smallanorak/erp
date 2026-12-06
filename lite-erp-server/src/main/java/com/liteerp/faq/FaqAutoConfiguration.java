package com.liteerp.faq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * FAQ 接入装配：把 {@link FaqProperties} 绑定到 {@code liteerp.faq}，并按开关装配客户端。
 *
 * <p>{@code liteerp.faq.enabled=false} 时，FaqClient 与 FaqController 都不注册，
 * 前端调用 {@code /api/faq/**} 得到 404，界面据此提示「帮助服务未配置」。</p>
 *
 * <p>{@link FaqGuard} 与问答代理同生共死：代理在，护栏就在，不允许出现"开了问答没开护栏"的状态。</p>
 */
@Configuration
@EnableConfigurationProperties({FaqProperties.class, FaqGuardProperties.class})
public class FaqAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "liteerp.faq", name = "enabled", havingValue = "true")
    public FaqClient faqClient(FaqProperties properties, ObjectMapper objectMapper) {
        return new FaqClient(properties, objectMapper);
    }

    @Bean
    @ConditionalOnProperty(prefix = "liteerp.faq", name = "enabled", havingValue = "true")
    public FaqGuard faqGuard(FaqGuardProperties properties) {
        return new FaqGuard(properties);
    }
}
