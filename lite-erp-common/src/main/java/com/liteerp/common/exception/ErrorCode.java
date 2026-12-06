package com.liteerp.common.exception;

import lombok.Getter;

/**
 * 业务错误码。
 * 规划：1xxx 主数据 / 2xxx 库存 / 3xxx 采购 / 4xxx 销售 / 5xxx 财务 / 9xxx 系统。
 */
@Getter
public enum ErrorCode {

    SUCCESS(0, "成功"),
    PARAM_ERROR(400, "参数校验失败"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无访问权限"),
    NOT_FOUND(404, "资源不存在"),
    SYSTEM_ERROR(500, "系统繁忙，请稍后重试"),

    MASTER_DATA_DUPLICATE(1001, "编码已存在"),
    MASTER_DATA_IN_USE(1002, "该数据已被业务引用，不能删除"),

    STOCK_NOT_ENOUGH(2001, "库存不足"),
    STOCK_FROZEN(2002, "库存已冻结，请先解冻"),
    INV_ADJUSTMENT_STATUS_INVALID(2003, "调整单状态不允许该操作"),

    PUR_ORDER_STATUS_INVALID(3001, "采购单状态不允许该操作"),
    PUR_RECEIPT_QTY_EXCEED(3002, "入库数量超过订单可入库数量"),

    SAL_ORDER_STATUS_INVALID(4001, "销售单状态不允许该操作"),
    SAL_SHIPMENT_QTY_EXCEED(4002, "出库数量超过订单可出库数量"),
    SAL_CREDIT_EXCEED(4004, "客户信用额度不足"),
    SAL_PRICE_BELOW_FLOOR(4005, "低于物料最低售价"),

    FIN_ACCOUNT_STATUS_INVALID(5001, "往来账状态不允许该操作"),
    FIN_ACCOUNT_SETTLED_CANNOT_REVERSE(5002, "往来账已发生核销，请先反核销再红冲"),
    FIN_SETTLEMENT_ALREADY_REVERSED(5003, "该收付款单已反核销，不能重复操作"),
    FIN_SETTLEMENT_NOT_REVERSIBLE(5004, "当前收付款单状态不允许反核销"),
    FIN_ACCOUNT_REVERSED_CANNOT_SETTLE(5005, "往来账已红冲，不能核销或反核销"),

    DOC_STATUS_NOT_REVERSIBLE(6001, "当前单据状态不允许红冲"),
    DOC_ALREADY_REVERSED(6002, "该单据已红冲，不能重复操作"),
    DOC_NOT_FOUND(6003, "单据不存在"),

    // 退货与调拨
    PUR_RETURN_QTY_EXCEED(3003, "退货数量超过原单可退数量"),
    SAL_RETURN_QTY_EXCEED(4003, "退货数量超过原单可退数量"),
    INV_TRANSFER_INVALID(2004, "调拨单不允许该操作"),

    // 发票台账
    FIN_INVOICE_STATUS_INVALID(5006, "发票状态不允许该操作"),
    FIN_INVOICE_AMOUNT_EXCEED(5007, "勾稽金额超过发票剩余可勾稽金额"),

    // 审批
    WF_INSTANCE_RUNNING(7001, "该单据已在审批中"),
    WF_TASK_HANDLED(7002, "该待办已被处理"),
    WF_NOT_CONFIGURED(7003, "审批流程未配置或已停用"),
    WF_BIZ_NOT_SUPPORTED(7004, "该业务类型未接入审批"),
    WF_STATUS_INVALID(7005, "审批状态不允许该操作"),
    WF_NO_APPROVER(7006, "流程没有可用的审批人"),

    TENANT_INVALID(9001, "租户不存在或已停用"),
    TENANT_DISABLED(9002, "租户已停用"),
    LOGIN_FAILED(9003, "账号或密码错误"),
    ACCOUNT_DISABLED(9004, "账号已被停用");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}