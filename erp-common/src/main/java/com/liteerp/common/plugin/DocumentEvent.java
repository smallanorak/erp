package com.liteerp.common.plugin;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 单据事件。插件通过它拿到"发生了什么"，而不是去数据库里反查。
 *
 * @param type      业务类型，如 PUR_RECEIPT / SAL_SHIPMENT / STOCK_TRANSFER_IN
 * @param docNo     单据号
 * @param docId     单据主键
 * @param partnerId 往来单位 id（无则 null）
 * @param amount    涉及金额（无则 null）
 * @param occurredAt 发生时间
 * @param payload   附加数据，给插件自定义用，避免为了一个字段改接口
 */
public record DocumentEvent(String type, String docNo, Long docId, Long partnerId,
                            BigDecimal amount, LocalDateTime occurredAt,
                            Map<String, Object> payload) {

    public static DocumentEvent of(String type, String docNo, Long docId, Long partnerId, BigDecimal amount) {
        return new DocumentEvent(type, docNo, docId, partnerId, amount, LocalDateTime.now(), Map.of());
    }
}