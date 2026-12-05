package com.liteerp.common.enums;

/**
 * 库存变动业务类型。所有库存变动必须携带来源单据与业务类型，禁止裸改库存。
 */
public enum BizType {

    PUR_RECEIPT("采购入库", 1),
    PUR_RECEIPT_REVERSE("采购入库红冲", -1),
    SAL_SHIPMENT("销售出库", -1),
    SAL_SHIPMENT_REVERSE("销售出库红冲", 1),
    PUR_RETURN("采购退货", -1),
    PUR_RETURN_REVERSE("采购退货红冲", 1),
    SAL_RETURN("销售退货", 1),
    SAL_RETURN_REVERSE("销售退货红冲", -1),
    STOCK_TRANSFER_OUT("调拨出库", -1),
    STOCK_TRANSFER_IN("调拨入库", 1),
    STOCK_TRANSFER_OUT_REVERSE("调拨出库红冲", 1),
    STOCK_TRANSFER_IN_REVERSE("调拨入库红冲", -1),
    STOCK_ADJUST_IN("库存调整-盘盈", 1),
    STOCK_ADJUST_IN_REVERSE("盘盈红冲", -1),
    STOCK_ADJUST_OUT("库存调整-盘亏", -1),
    STOCK_ADJUST_OUT_REVERSE("盘亏红冲", 1),
    STOCK_INIT("期初建账", 1);

    private final String label;
    /** 方向：1 入 / -1 出 / 0 双向 */
    private final int direction;

    BizType(String label, int direction) {
        this.label = label;
        this.direction = direction;
    }

    public String getLabel() {
        return label;
    }

    public int getDirection() {
        return direction;
    }
}