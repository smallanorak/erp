package com.liteerp.masterdata.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import com.liteerp.masterdata.support.CodedEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_material")
@Schema(description = "物料")
public class MdMaterial extends BaseEntity implements CodedEntity {

    @NotBlank(message = "物料编码不能为空")
    @Schema(description = "物料编码")
    private String code;

    @NotBlank(message = "物料名称不能为空")
    @Schema(description = "物料名称")
    private String name;

    @Schema(description = "规格型号")
    private String spec;

    @Schema(description = "分类")
    private String category;

    @Schema(description = "计量单位 ID")
    private Long unitId;

    @Schema(description = "计量单位名称，冗余存储便于单据展示")
    private String unitName;

    @Schema(description = "副单位 ID，可空；用于按吨/桶/箱等大单位录入")
    private Long auxUnitId;

    @Schema(description = "副单位名称")
    private String auxUnitName;

    @Schema(description = "换算率：1 副单位 = aux_rate 主单位。例如主单位公斤、副单位吨，则 1000")
    private BigDecimal auxRate;

    @Schema(description = "条码")
    private String barcode;

    @Schema(description = "参考采购价")
    private BigDecimal purchasePrice;

    @Schema(description = "参考销售价")
    private BigDecimal salePrice;

    @Schema(description = "最低售价（主单位口径），低于此价下单需要放行权限；0 表示不限价")
    private BigDecimal minPrice;

    @Schema(description = "安全库存")
    private BigDecimal safetyStock;

    @Schema(description = "是否启用批次管理 1 启用 / 0 不启用；启用后入出库必须带批次号")
    private Integer batchManaged;

    /** 默认税率（%），用于价税分离；0 表示免税 */
    private BigDecimal taxRate;

    /** 保质期天数，0 表示不管效期；启用后入库需录生产日期并自动推算到期日 */
    private Integer shelfLifeDays;

    @Schema(description = "1 启用 / 0 停用")
    private Integer status;

    private String remark;
}