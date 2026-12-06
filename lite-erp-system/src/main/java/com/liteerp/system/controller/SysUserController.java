package com.liteerp.system.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.system.dto.UserSaveRequest;
import com.liteerp.system.dto.UserVO;
import com.liteerp.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "02-用户管理")
@RestController
@RequestMapping("/api/system/users")
@RequiredArgsConstructor
public class SysUserController {

    private final SysUserService userService;

    @Operation(summary = "用户分页")
    @GetMapping
    @PreAuthorize("hasAuthority('sys:user')")
    public Result<PageResult<UserVO>> page(PageQuery query) {
        return Result.ok(userService.pageUsers(query));
    }

    @Operation(summary = "人员下拉（审批节点指定人、部门负责人）")
    @GetMapping("/options")
    // 只给真正需要选人的三类页面：审批流程配置、部门负责人、员工绑定登录账号。
    // 不加这层，任何登录账号都能把本租户的账号清单拉下来。
    @PreAuthorize("hasAnyAuthority('sys:user','sys:dept','sys:employee','wf:config')")
    public Result<java.util.List<UserVO>> options(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String roleCode) {
        return Result.ok(userService.options(keyword, roleCode));
    }

    @Operation(summary = "新增或修改用户")
    @PostMapping
    @PreAuthorize("hasAuthority('sys:user')")
    @AuditLog(module = "系统", action = "保存用户")
    public Result<Long> save(@Valid @RequestBody UserSaveRequest request) {
        return Result.ok(userService.saveUser(request));
    }

    @Operation(summary = "删除用户")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('sys:user')")
    @AuditLog(module = "系统", action = "删除用户")
    public Result<Void> delete(@PathVariable Long id) {
        userService.deleteUser(id);
        return Result.ok();
    }

    @Operation(summary = "重置密码")
    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('sys:user')")
    @AuditLog(module = "系统", action = "重置密码")
    public Result<Void> resetPassword(@PathVariable Long id,
                                      @RequestParam(required = false) String password) {
        userService.resetPassword(id, password);
        return Result.ok();
    }
}