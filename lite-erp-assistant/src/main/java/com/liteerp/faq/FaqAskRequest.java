package com.liteerp.faq;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * LiteERP 侧问答请求体，对应 FAQ Platform 的 {@code AskRequest}。
 *
 * @param question  用户问题
 * @param topK      期望召回条数，缺省由 FAQ Platform 配置决定
 * @param sessionId 会话标识，便于多轮串联
 */
public record FaqAskRequest(
        @NotBlank(message = "问题不能为空") @Size(max = 500, message = "问题长度不能超过 500") String question,
        Integer topK,
        String sessionId) {}
