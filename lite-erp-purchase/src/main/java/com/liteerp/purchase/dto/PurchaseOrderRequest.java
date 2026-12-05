package com.liteerp.purchase.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Schema(description = "采购订单保存请求")
public class PurchaseOrderRequest {

    @Schema(description = "订单 ID，新增时为空")
    private Long id;

    @NotNull(message = "请选择供应商")
    private Long supplierId;

    private LocalDate orderDate;
    private LocalDate expectDate;

    @Schema(description = "默认收货仓库")
    private Long warehouseId;

    private String remark;

    @Valid
    @NotEmpty(message = "请至少录入一行采购明细")
    private List<Item> items;

    @Data
    @Schema(description = "采购明细行")
    public static class Item {
        @NotNull(message = "请选择物料")
        private Long materialId;

        @NotNull(message = "数量不能为空")
        private BigDecimal qty;

        @NotNull(message = "单价不能为空")
        private BigDecimal price;

        @Schema(description = "录入单位：留空按物料主单位；可填副单位（如吨），按换算率折算")
        private String unit;

        private String remark;
    }
}