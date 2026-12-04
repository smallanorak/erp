package com.liteerp.masterdata.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import com.liteerp.masterdata.support.CodedEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("md_warehouse")
@Schema(description = "仓库")
public class MdWarehouse extends BaseEntity implements CodedEntity {

    @NotBlank(message = "仓库编码不能为空")
    private String code;

    @NotBlank(message = "仓库名称不能为空")
    private String name;

    private String address;
    private String manager;
    private String phone;

    @Schema(description = "1 启用 / 0 停用")
    private Integer status;

    private String remark;
}