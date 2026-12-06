package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.system.dto.DeptTreeNode;
import com.liteerp.system.entity.SysDept;
import com.liteerp.system.service.SysDeptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "08-部门")
@RestController
@RequestMapping("/api/system/depts")
@RequiredArgsConstructor
public class SysDeptController {

    private final SysDeptService deptService;

    @Operation(summary = "部门列表（扁平）")
    @GetMapping
    @PreAuthorize("hasAnyAuthority('sys:dept','sys:employee')")
    public Result<List<SysDept>> list() {
        return Result.ok(deptService.listAll());
    }

    @Operation(summary = "部门树")
    @GetMapping("/tree")
    @PreAuthorize("hasAnyAuthority('sys:dept','sys:employee')")
    public Result<List<DeptTreeNode>> tree() {
        return Result.ok(deptService.tree());
    }

    @Operation(summary = "新增或修改部门")
    @PostMapping
    @PreAuthorize("hasAuthority('sys:dept')")
    @AuditLog(module = "系统", action = "保存部门")
    public Result<Long> save(@RequestBody SysDept dept) {
        return Result.ok(deptService.saveDept(dept));
    }

    @Operation(summary = "删除部门（有员工时禁止）")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('sys:dept')")
    @AuditLog(module = "系统", action = "删除部门")
    public Result<Void> remove(@PathVariable Long id) {
        deptService.deleteDept(id);
        return Result.ok();
    }
}