package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_permission")
@Schema(description = "权限码")
public class SysPermission extends BaseEntity {

    @Schema(description = "权限码，形如 pur:receipt")
    private String code;

    @Schema(description = "权限名称")
    private String name;

    @Schema(description = "所属模块")
    private String module;

    @Schema(description = "MENU 菜单 / ACTION 动作")
    private String type;

    @Schema(description = "排序")
    private Integer sortNo;
}