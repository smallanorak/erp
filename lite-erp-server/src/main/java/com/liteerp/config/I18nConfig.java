package com.liteerp.config;

import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import java.util.Locale;

/**
 * 国际化基础设施。
 *
 * <p>界面文案分两份：中文（messages_zh_CN）与英文兜底（messages）。
 * 目前只有菜单、动作、状态、报表指标这些"跨行业通用词"有多语言，
 * 行业术语仍以中文为准——半翻译比不翻译更容易误导人。</p>
 */
@Configuration
public class I18nConfig {

    public static final Locale DEFAULT_LOCALE = Locale.SIMPLIFIED_CHINESE;

    @Bean
    public MessageSource messageSource() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("classpath:i18n/messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        source.setUseCodeAsDefaultMessage(true);
        source.setCacheSeconds(60);
        return source;
    }
}