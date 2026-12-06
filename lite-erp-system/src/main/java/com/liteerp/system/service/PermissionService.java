package com.liteerp.system.service;

import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.system.entity.SysPermission;
import com.liteerp.system.entity.SysRolePermission;
import com.liteerp.system.mapper.SysPermissionMapper;
import com.liteerp.system.mapper.SysRolePermissionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 权限码服务。
 *
 * <p>设计取舍：权限码在<b>登录时</b>算好塞进 JWT，每个请求默认不查库。</p>
 *
 * <p>但 token 是快照：改了角色权限、或发版补了新的权限码之后，当事人手里的旧 token
 * 仍是旧集合，表现为"权限给了还是 403"。所以 JWT 过滤器会按 {@code AuthorityRefresher}
 * 回源刷新一次，带 60 秒缓存（见 {@code UserAuthorityRefresher}）。既保证改权限一分钟内
 * 生效，也不至于每个请求都打库。</p>
 *
 * <p>超级管理员（sys_user.is_admin = 1）不走角色关联，直接拿全量权限码，
 * 这样即使角色配置被改坏，也总有人能进系统把它修回来。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionService {

    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;

    /** 某用户实际拥有的权限码集合 */
    public List<String> codesOf(Long tenantId, Long userId, boolean admin) {
        if (admin) {
            return permissionMapper.selectAllCodes(tenantId);
        }
        return permissionMapper.selectCodesByUserId(tenantId, userId);
    }

    public List<SysPermission> all() {
        return permissionMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<SysPermission>()
                        .orderByAsc("sort_no"));
    }

    public List<Long> permissionIdsOfRole(Long tenantId, Long roleId) {
        return permissionMapper.selectIdsByRoleId(tenantId, roleId);
    }

    /**
     * 覆盖式保存角色权限。先清空再插入，不做增量 diff——
     * 权限集合规模只有几十条，diff 带来的复杂度不值得。
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveRolePermissions(Long tenantId, Long roleId, List<Long> permissionIds) {
        rolePermissionMapper.deleteByRolePhysically(tenantId, roleId);
        if (permissionIds == null || permissionIds.isEmpty()) {
            return;
        }
        for (Long permissionId : permissionIds) {
            SysPermission permission = permissionMapper.selectById(permissionId);
            if (permission == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "权限不存在：" + permissionId);
            }
            SysRolePermission rp = new SysRolePermission();
            rp.setRoleId(roleId);
            rp.setPermissionId(permissionId);
            rolePermissionMapper.insert(rp);
        }
        log.info("角色 {} 权限已更新，共 {} 项", roleId, permissionIds.size());
    }
}