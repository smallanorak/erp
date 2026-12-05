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
@Schema(description = "采购入库保存请求")
public class PurchaseReceiptRequest {

    private Long id;

    @NotNull(message = "请选择采购订单")
    private Long orderId;

    @NotNull(message = "请选择入库仓库")
    private Long warehouseId;

    private LocalDate receiptDate;
    private String remark;

    @Valid
    @NotEmpty(message = "请至少录入一行入库明细")
    private List<Item> items;

    @Data
    @Schema(description = "入库明细行")
    public static class Item {

        @Schema(description = "对应采购订单行 ID")
        private Long orderItemId;

        @NotNull(message = "请选择物料")
        private Long materialId;

        @NotNull(message = "数量不能为空")
        private BigDecimal qty;

        @NotNull(message = "单价不能为空")
        private BigDecimal price;

        @Schema(description = "批次号，物料启用批次管理时必填")
        private String batchNo;

        @Schema(description = "生产日期，留空按物料保质期从入库日推算")
        private LocalDate productionDate;

        @Schema(description = "到期日，留空由生产日期 + 保质期推算")
        private LocalDate expiryDate;

        @Schema(description = "录入单位：留空按物料主单位；可填副单位，按换算率折算")
        private String unit;
    }
}