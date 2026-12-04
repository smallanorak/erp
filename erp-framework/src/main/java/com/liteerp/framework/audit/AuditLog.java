package com.liteerp.framework.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作审计注解。标在 Controller 方法上，自动记录谁在什么时候做了什么、结果如何。
 * 中小企业做 ERP 最怕"账对不上、人说不清"，审计日志是最低成本的对账凭证。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditLog {

    /** 业务模块，如 采购 / 销售 / 库存 */
    String module();

    /** 动作，如 新增采购订单 / 确认入库 */
    String action();
}