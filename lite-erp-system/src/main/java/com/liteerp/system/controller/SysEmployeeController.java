package com.liteerp.system.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.system.dto.EmployeeOptionVO;
import com.liteerp.system.dto.EmployeeVO;
import com.liteerp.system.entity.SysEmployee;
import com.liteerp.system.service.SysEmployeeService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "09-员工档案")
@RestController
@RequestMapping("/api/system/employees")
@RequiredArgsConstructor
public class SysEmployeeController {

    private final SysEmployeeService employeeService;

    @Operation(summary = "员工分页")
    @GetMapping
    @PreAuthorize("hasAuthority('sys:employee')")
    public Result<PageResult<EmployeeVO>> page(PageQuery query,
                                               @RequestParam(required = false) Long deptId,
                                               @RequestParam(required = false) Integer status) {
        return Result.ok(employeeService.page(query, deptId, status));
    }

    @Operation(summary = "在职员工列表（下拉用，仅基本字段）")
    @GetMapping("/options")
    public Result<List<EmployeeOptionVO>> options() {
        return Result.ok(employeeService.listOptions());
    }

    @Operation(summary = "我的档案")
    @GetMapping("/me")
    public Result<SysEmployee> myProfile() {
        return Result.ok(employeeService.myProfile());
    }

    @Operation(summary = "修改我的资料（仅联系方式）")
    @PostMapping("/me")
    @AuditLog(module = "系统", action = "修改个人资料")
    public Result<Long> updateMyProfile(@RequestBody SysEmployee employee) {
        return Result.ok(employeeService.updateMyProfile(employee));
    }

    @Operation(summary = "新增或修改员工")
    @PostMapping
    @PreAuthorize("hasAuthority('sys:employee')")
    @AuditLog(module = "系统", action = "保存员工档案")
    public Result<Long> save(@RequestBody SysEmployee employee) {
        return Result.ok(employeeService.saveEmployee(employee));
    }

    @Operation(summary = "删除员工")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('sys:employee')")
    @AuditLog(module = "系统", action = "删除员工档案")
    public Result<Void> remove(@PathVariable Long id) {
        employeeService.deleteEmployee(id);
        return Result.ok();
    }
}