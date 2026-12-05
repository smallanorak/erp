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
@TableName("md_unit")
@Schema(description = "计量单位")
public class MdUnit extends BaseEntity implements CodedEntity {

    @NotBlank(message = "单位编码不能为空")
    private String code;

    @NotBlank(message = "单位名称不能为空")
    private String name;

    @Schema(description = "1 启用 / 0 停用")
    private Integer status;
}