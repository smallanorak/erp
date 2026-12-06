package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends BaseEntity {

    private String code;
    private String name;
    private String remark;

    /** 数据范围：ALL 本租户全部 / DEPT 本部门 / SELF 本人 */
    private String dataScope;
}