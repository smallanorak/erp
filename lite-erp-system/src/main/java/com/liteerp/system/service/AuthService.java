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
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 认证服务。
 *
 * <p>v1.5.1 的两处硬化：</p>
 * <ol>
 *   <li><b>登录按账套定位</b>——用户名从全局唯一改成租户内唯一后，"只按 username 查一条"
 *       会随机命中某个租户，等于可能登进别人的账套。现在支持 tenantCode，且同名多账套时
 *       必须显式指定。</li>
 *   <li><b>失败节流</b>——连续失败 5 次锁 10 分钟，见 {@link LoginAttemptService}。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final Set<String> WEAK_PASSWORDS = Set.of("admin123", "12345678", "password", "liteerp123");

    private final SysUserMapper userMapper;
    private final SysTenantMapper tenantMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final PermissionService permissionService;
    private final LoginAttemptService attemptService;

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        String username = request.getUsername().trim();

        long locked = attemptService.lockedSeconds(username);
        if (locked > 0) {
            long minutes = (locked + 59) / 60;
            throw BizException.of(ErrorCode.LOGIN_FAILED, "登录失败次数过多，请 " + minutes + " 分钟后再试");
        }

        SysUser user = locateUser(username, request.getTenantCode());
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            attemptService.onFailure(username);
            throw BizException.of(ErrorCode.LOGIN_FAILED);
        }
        attemptService.onSuccess(username);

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

        boolean mustChange = user.getMustChangePwd() != null && user.getMustChangePwd() == 1;
        LoginResponse.UserInfo info = new LoginResponse.UserInfo(user.getId(), user.getUsername(),
                user.getRealName(), tenantId, tenant.getCode(), tenant.getName(),
                admin, roles, permissions, mustChange);
        return new LoginResponse(token, tokenProvider.ttlSeconds(), info);
    }

    /**
     * 定位账号：给了账套编码就精确匹配；没给则要求该账号在全局唯一，
     * 命中多个时直接拒绝并要求补账套，绝不"猜一个"。
     */
    private SysUser locateUser(String username, String tenantCode) {
        if (StringUtils.hasText(tenantCode)) {
            return userMapper.selectByUsernameAndTenantCode(username, tenantCode.trim());
        }
        long sameName = userMapper.countByUsernameIgnoreTenant(username);
        if (sameName > 1) {
            throw BizException.of(ErrorCode.LOGIN_FAILED,
                    "该账号在多个账套中存在，请填写账套编码后再登录");
        }
        return userMapper.selectByUsernameIgnoreTenant(username);
    }

    @Transactional(readOnly = true)
    public LoginResponse.UserInfo currentUser() {
        LoginUser loginUser = SecurityUtils.currentUser();
        SysTenant tenant = tenantMapper.selectById(loginUser.getTenantId());
        SysUser self = userMapper.selectById(loginUser.getUserId());
        boolean admin = loginUser.getRoles() != null && loginUser.getRoles().contains("ADMIN");
        boolean mustChange = self != null && self.getMustChangePwd() != null && self.getMustChangePwd() == 1;
        return new LoginResponse.UserInfo(loginUser.getUserId(), loginUser.getUsername(),
                loginUser.getRealName(), loginUser.getTenantId(),
                tenant == null ? loginUser.getTenantCode() : tenant.getCode(),
                tenant == null ? "" : tenant.getName(), admin, loginUser.getRoles(),
                loginUser.getPermissions(), mustChange);
    }

    /**
     * 本人改密。改完清除 must_change_pwd 标记；旧 token 仍然有效到过期（无状态 JWT 的固有代价），
     * 但下次登录只能用新口令。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(String oldPassword, String newPassword) {
        LoginUser current = SecurityUtils.currentUser();
        SysUser user = userMapper.selectById(current.getUserId());
        if (user == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "原密码不正确");
        }
        if (newPassword == null || newPassword.trim().length() < MIN_PASSWORD_LENGTH) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "新密码至少 " + MIN_PASSWORD_LENGTH + " 位");
        }
        if (WEAK_PASSWORDS.contains(newPassword.trim().toLowerCase())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "该密码过于常见，请换一个");
        }
        if (newPassword.equals(oldPassword)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "新密码不能与原密码相同");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setMustChangePwd(0);
        userMapper.updateById(user);
        log.info("用户 {}({}) 修改了自己的密码", user.getUsername(), user.getId());
    }
}