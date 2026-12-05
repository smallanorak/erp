package com.liteerp.framework.security;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 登录态主体。直接作为 SecurityContext 的 principal，避免再包一层 UserDetails。
 *
 * <p>{@link #roles} 与 {@link #permissions} 都随 JWT 下发：角色用于粗粒度判断，
 * 权限码用于 @PreAuthorize 逐动作校验。</p>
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
    private List<String> permissions;
}