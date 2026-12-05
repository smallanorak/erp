package com.liteerp.system.service;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.security.JwtTokenProvider;
import com.liteerp.framework.security.LoginUser;
import com.liteerp.framework.security.SecurityUtils;
import com.liteerp.system.dto.LoginRequest;
import com.liteerp.system.dto.LoginResponse;
import com.liteerp.system.entity.SysTenant;
import com.liteerp.system.entity.SysUser;
import com.liteerp.system.mapper.SysTenantMapper;
import com.liteerp.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 认证服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final SysTenantMapper tenantMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final PermissionService permissionService;

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        SysUser user = userMapper.selectByUsernameIgnoreTenant(request.getUsername());
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw BizException.of(ErrorCode.LOGIN_FAILED);
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw BizException.of(ErrorCode.ACCOUNT_DISABLED);
        }

        Long tenantId = userMapper.selectTenantId(user.getId());
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            throw BizException.of(ErrorCode.TENANT_INVALID);
        }
        if (tenant.getStatus() == null || tenant.getStatus() != 1) {
            throw BizException.of(ErrorCode.TENANT_DISABLED);
        }

        // 角色查询走租户插件，必须先建立上下文
        TenantContext.set(tenantId, user.getId(), user.getUsername());
        List<String> roles;
        List<String> permissions;
        boolean admin = user.getIsAdmin() != null && user.getIsAdmin() == 1;
        try {
            roles = userMapper.selectRoleCodes(user.getId());
            permissions = permissionService.codesOf(tenantId, user.getId(), admin);
        } finally {
            TenantContext.clear();
        }

        LoginUser loginUser = new LoginUser(user.getId(), tenantId, tenant.getCode(),
                user.getUsername(), user.getRealName(), roles, permissions);
        String token = tokenProvider.create(loginUser);

        LoginResponse.UserInfo info = new LoginResponse.UserInfo(user.getId(), user.getUsername(),
                user.getRealName(), tenantId, tenant.getCode(), tenant.getName(),
                admin, roles, permissions);
        return new LoginResponse(token, tokenProvider.ttlSeconds(), info);
    }

    @Transactional(readOnly = true)
    public LoginResponse.UserInfo currentUser() {
        LoginUser loginUser = SecurityUtils.currentUser();
        SysTenant tenant = tenantMapper.selectById(loginUser.getTenantId());
        boolean admin = loginUser.getRoles() != null && loginUser.getRoles().contains("ADMIN");
        return new LoginResponse.UserInfo(loginUser.getUserId(), loginUser.getUsername(),
                loginUser.getRealName(), loginUser.getTenantId(),
                tenant == null ? loginUser.getTenantCode() : tenant.getCode(),
                tenant == null ? "" : tenant.getName(), admin, loginUser.getRoles(),
                loginUser.getPermissions());
    }
}