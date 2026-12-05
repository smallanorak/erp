package com.liteerp.faq;

import jakarta.validation.constraints.NotNull;

/**
 * LiteERP 侧反馈请求体，对应 FAQ Platform 的 {@code FeedbackRequest}。
 *
 * @param traceId 问答响应的 traceId
 * @param faqId   命中的 FAQ 编号（可空）
 * @param useful  有用 / 无用
 * @param remark  备注（可空）
 */
public record FaqFeedbackRequest(String traceId, Long faqId,
                                 @NotNull(message = "评价不能为空") Boolean useful,
                                 String remark) {}
