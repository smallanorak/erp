package com.liteerp.common.enums;

/**
 * 单据状态机。
 *
 * <pre>
 * DRAFT --confirm--> CONFIRMED --close--> CLOSED
 *   |                     |
 *   +----cancel-----------+--cancel(仅未发生下游动作)--> CANCELLED
 * </pre>
 */
public enum DocStatus {

    /** 草稿：可自由修改，不影响库存与账务 */
    DRAFT("草稿"),
    /** 已确认：已过账，产生库存/账务影响，不可改单 */
    CONFIRMED("已确认"),
    /** 已完成：下游已全部执行（如订单已全部入库） */
    CLOSED("已完成"),
    /** 已作废 */
    CANCELLED("已作废");

    private final String label;

    DocStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isEditable() {
        return this == DRAFT;
    }

    public boolean isEffective() {
        return this == CONFIRMED || this == CLOSED;
    }
}