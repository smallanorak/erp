package com.liteerp.system.dto;

import com.liteerp.system.entity.SysEmployee;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 员工列表项：多带一个登录账号名，避免前端为了显示账号再查一次用户接口。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class EmployeeVO extends SysEmployee {

    private String username;
}