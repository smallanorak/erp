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
 * <p>设计取舍：权限码在<b>登录时</b>算好塞进 JWT，而不是每个请求查库。
 * 好处是一次请求零额外查询；代价是管理员改了权限，当事人要重新登录才生效。
 * 中小企业一个账套就几个人，这个代价换来的简单性划算——但要写进文档，
 * 否则会出现"我明明给了权限他还是 403"的工单。</p>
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