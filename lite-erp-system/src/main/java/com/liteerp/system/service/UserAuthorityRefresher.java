package com.liteerp.system.service;

import com.liteerp.common.context.TenantContext;
import com.liteerp.framework.security.AuthorityRefresher;
import com.liteerp.system.entity.SysUser;
import com.liteerp.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 按账号重算角色与权限，供 JWT 过滤器刷新旧 token 使用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAuthorityRefresher implements AuthorityRefresher {

    private final SysUserMapper userMapper;
    private final PermissionService permissionService;

    @Override
    public Result load(Long tenantId, Long userId) {
        // 关联表查询走租户插件，必须先有上下文；调用方（过滤器）不保证已经设好，这里兜一层
        boolean owned = TenantContext.getTenantId() == null;
        if (owned) {
            TenantContext.set(tenantId, userId, null);
        }
        try {
            SysUser user = userMapper.selectById(userId);
            if (user == null || user.getStatus() == null || user.getStatus() != 1) {
                return null;
            }
            boolean admin = user.getIsAdmin() != null && user.getIsAdmin() == 1;
            List<String> roles = userMapper.selectRoleCodes(userId);
            List<String> permissions = permissionService.codesOf(tenantId, userId, admin);
            return new Result(roles, permissions);
        } finally {
            if (owned) {
                TenantContext.clear();
            }
        }
    }
}