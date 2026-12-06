package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import com.liteerp.common.context.TenantContext;
import com.liteerp.system.entity.SysPermission;
import com.liteerp.system.entity.SysRole;
import com.liteerp.system.mapper.SysRoleMapper;
import com.liteerp.system.service.PermissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "03-角色与权限")
@RestController
@RequestMapping("/api/system/roles")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleMapper roleMapper;
    private final PermissionService permissionService;

    @Operation(summary = "角色列表")
    @GetMapping
    @PreAuthorize("hasAuthority('sys:role')")
    public Result<List<SysRole>> list() {
        return Result.ok(roleMapper.selectList(null));
    }

    @Operation(summary = "角色下拉（审批节点按角色选人）")
    @GetMapping("/options")
    public Result<List<SysRole>> options() {
        return Result.ok(roleMapper.selectList(null));
    }

    @Operation(summary = "全部权限码（含菜单与动作）")
    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('sys:role')")
    public Result<List<SysPermission>> permissions() {
        return Result.ok(permissionService.all());
    }

    @Operation(summary = "某角色已授予的权限 ID 列表")
    @GetMapping("/{id}/permissions")
    @PreAuthorize("hasAuthority('sys:role')")
    public Result<List<Long>> rolePermissions(@PathVariable Long id) {
        return Result.ok(permissionService.permissionIdsOfRole(TenantContext.getTenantId(), id));
    }

    @Operation(summary = "覆盖式保存角色权限（一分钟内自动生效，无需重新登录）")
    @PutMapping("/{id}/permissions")
    @PreAuthorize("hasAuthority('sys:role')")
    public Result<Void> saveRolePermissions(@PathVariable Long id, @RequestBody List<Long> permissionIds) {
        permissionService.saveRolePermissions(TenantContext.getTenantId(), id, permissionIds);
        return Result.ok();
    }
}