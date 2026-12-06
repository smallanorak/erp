package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 员工档案。
 *
 * <p>与登录账号（sys_user）解耦：员工可以没有账号，账号也可以不属于任何员工。
 * user_id 只用来回答"这个登录人属于哪个部门、部门负责人是谁"。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_employee")
@Schema(description = "员工档案")
public class SysEmployee extends BaseEntity {

    private String empNo;
    private String name;
    private String gender;
    private String phone;
    private String email;

    private Long deptId;
    private String deptName;
    private String position;

    @Schema(description = "关联登录账号，可空")
    private Long userId;

    private LocalDate hireDate;

    @Schema(description = "1 在职 0 离职")
    private Integer status;

    private String remark;
}