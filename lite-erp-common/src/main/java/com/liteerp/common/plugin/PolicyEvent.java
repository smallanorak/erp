package com.liteerp.common.plugin;

import java.math.BigDecimal;

/**
 * 业务规则越线事件。
 *
 * <p>信用额度、最低售价这类闸门，正常情况是"拦住"。但管理员有权放行，
 * 放行这件事本身就是一条需要留痕的业务事件：谁放的、放了多少、哪个客户。
 * 插件可以据此发审批提醒、写外部风控系统，或者只是记一笔。</p>
 *
 * @param kind       越线类型：{@code CREDIT_OVERRIDE} / {@code FLOOR_OVERRIDE}
 * @param docNo      单据号
 * @param partnerId  往来单位 ID（无则为 null）
 * @param partnerName 往来单位名称
 * @param amount     本单金额
 * @param limit      被越过的阈值（信用额度或最低售价）
 */
public record PolicyEvent(String kind, String docNo, Long partnerId, String partnerName,
                          BigDecimal amount, BigDecimal limit) {
}
