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
@TableName("md_customer")
@Schema(description = "客户")
public class MdCustomer extends BaseEntity implements CodedEntity {

    @NotBlank(message = "客户编码不能为空")
    private String code;

    @NotBlank(message = "客户名称不能为空")
    private String name;

    private String contact;
    private String phone;
    private String address;

    @Schema(description = "信用额度")
    private BigDecimal creditLimit;

    @Schema(description = "1 启用 / 0 停用")
    private Integer status;

    private String remark;
}