package com.liteerp.framework.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * JSON 输出约定：超出 JS 安全整数范围的 Long 一律输出为字符串。
 *
 * <p>背景：主键用 MyBatis-Plus 的雪花算法，19 位（约 2.1e18），
 * 而浏览器 {@code Number.MAX_SAFE_INTEGER} 只有 9007199254740991（16 位）。
 * 如果按 JSON number 下发，前端 JSON.parse 后末几位会被静默改写，
 * 拿这条 id 去查/改/删全部落空；单据类接口更危险——服务端 {@code saveOrUpdate}
 * 查不到就插入，等于凭空复制一条单。</p>
 *
 * <p>为什么不是"所有 Long 都转字符串"：分页的 {@code total}、{@code expiresIn}
 * 这类小整数前端要参与计算，转成字符串会破坏 el-pagination 之类的组件。
 * 所以这里只对"超出安全范围"的值转字符串，类型判断交给数值本身。</p>
 */
@Configuration
public class JsonConfig {

    /** JavaScript Number.MAX_SAFE_INTEGER = 2^53 - 1 */
    private static final long JS_MAX_SAFE_INTEGER = 9007199254740991L;

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jsSafeLongCustomizer() {
        return builder -> {
            SafeLongSerializer serializer = new SafeLongSerializer();
            builder.serializerByType(Long.class, serializer);
            builder.serializerByType(Long.TYPE, serializer);
        };
    }

    static class SafeLongSerializer extends JsonSerializer<Long> {
        @Override
        public void serialize(Long value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
            if (value == null) {
                gen.writeNull();
                return;
            }
            if (value > JS_MAX_SAFE_INTEGER || value < -JS_MAX_SAFE_INTEGER) {
                gen.writeString(value.toString());
            } else {
                gen.writeNumber(value);
            }
        }
    }
}