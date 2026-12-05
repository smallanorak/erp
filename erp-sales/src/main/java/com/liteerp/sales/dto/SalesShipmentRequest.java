package com.liteerp.sales.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Schema(description = "销售出库保存请求")
public class SalesShipmentRequest {

    private Long id;

    @NotNull(message = "请选择销售订单")
    private Long orderId;

    @NotNull(message = "请选择出库仓库")
    private Long warehouseId;

    private LocalDate shipmentDate;
    private String remark;

    @Valid
    @NotEmpty(message = "请至少录入一行出库明细")
    private List<Item> items;

    @Data
    @Schema(description = "出库明细行")
    public static class Item {
        private Long orderItemId;

        @NotNull(message = "请选择物料")
        private Long materialId;

        @NotNull(message = "数量不能为空")
        private BigDecimal qty;

        @NotNull(message = "单价不能为空")
        private BigDecimal price;

        @Schema(description = "批次号，物料启用批次管理时必填")
        private String batchNo;

        @Schema(description = "录入单位：留空按物料主单位；可填副单位，按换算率折算")
        private String unit;
    }
}