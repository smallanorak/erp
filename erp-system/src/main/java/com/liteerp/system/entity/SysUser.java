package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    private String username;

    @JsonIgnore
    private String password;

    private String realName;
    private String phone;
    private String email;
    /** 1 启用 / 0 停用 */
    private Integer status;
    /** 是否租户管理员 */
    private Integer isAdmin;
}