package com.liteerp.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 员工下拉选项：只给"选人"需要的最小字段。
 *
 * <p>不直接返回员工实体——手机号、邮箱、入职日期属于人事信息，
 * 不该因为"要选一个审批人"就向所有登录账号开放。</p>
 */
@Data
@Schema(description = "员工下拉选项")
public class EmployeeOptionVO {

    private Long id;
    private String empNo;
    private String name;
    private Long deptId;
    private String deptName;
    private String position;
    /** 关联的登录账号，没有绑定账号的员工返回 null */
    private Long userId;
}