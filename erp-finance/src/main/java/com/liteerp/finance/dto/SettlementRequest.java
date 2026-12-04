package com.liteerp.finance.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Schema(description = "收付款请求")
public class SettlementRequest {

    @NotBlank(message = "请选择收付款类型")
    @Schema(description = "RECEIPT 收款 / PAYMENT 付款")
    private String type;

    @NotBlank(message = "请选择往来单位类型")
    private String partnerType;

    @NotNull(message = "请选择往来单位")
    private Long partnerId;

    @NotBlank(message = "请选择结算方式")
    private String method;

    private LocalDate settleDate;

    private String remark;

    @Valid
    @NotEmpty(message = "请至少勾选一笔待核销单据")
    private List<Item> items;

    @Data
    @Schema(description = "核销明细")
    public static class Item {

        @NotNull(message = "应收应付单据不能为空")
        private Long arApId;

        @NotNull(message = "核销金额不能为空")
        private BigDecimal amount;
    }
}