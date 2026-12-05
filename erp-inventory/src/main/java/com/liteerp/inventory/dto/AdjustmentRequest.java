package com.liteerp.inventory.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 库存调整单请求 */
@Data
public class AdjustmentRequest {

    @NotNull(message = "请选择调整类型")
    private String adjustType;

    @NotNull(message = "请选择仓库")
    private Long warehouseId;

    private LocalDate adjustDate;

    /** 必填：说不清原因的调整就是账外账 */
    private String reason;

    private String remark;

    @NotEmpty(message = "至少填写一行调整明细")
    private List<Item> items;

    @Data
    public static class Item {
        @NotNull(message = "请选择物料")
        private Long materialId;

        @NotNull(message = "请填写调整数量")
        private BigDecimal qty;

        /** 盘盈入账单价；盘亏忽略，过账时按当前平均成本结转 */
        private BigDecimal price;

        /** 批次号：启用批次管理时必填 */
        private String batchNo;

        private String remark;
    }
}