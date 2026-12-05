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
@TableName("md_supplier")
@Schema(description = "供应商")
public class MdSupplier extends BaseEntity implements CodedEntity {

    @NotBlank(message = "供应商编码不能为空")
    private String code;

    @NotBlank(message = "供应商名称不能为空")
    private String name;

    private String contact;
    private String phone;
    private String address;
    private String bankName;
    private String bankAccount;

    @Schema(description = "1 启用 / 0 停用")
    private Integer status;

    private String remark;
}