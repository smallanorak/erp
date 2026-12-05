package com.liteerp.faq;

/**
 * LiteERP 侧问答结果，取自 FAQ Platform {@code AnswerResult} 的前端关心字段。
 *
 * @param source     FAQ / GENERATED / CHITCHAT / FALLBACK / REJECTED
 * @param answer     答案文本
 * @param traceId    链路 ID，反馈时回传
 * @param costMs     处理耗时
 * @param suggestion 兜底时的建议问题
 */
public record FaqAskResult(String source, String answer, String traceId, long costMs, String suggestion) {}
