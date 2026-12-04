package com.liteerp.framework.security;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 登录态主体。直接作为 SecurityContext 的 principal，避免再包一层 UserDetails。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginUser implements Serializable {

    private Long userId;
    private Long tenantId;
    private String tenantCode;
    private String username;
    private String realName;
    private List<String> roles;
}