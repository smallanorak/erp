package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import com.liteerp.system.entity.SysRole;
import com.liteerp.system.mapper.SysRoleMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "03-角色")
@RestController
@RequestMapping("/api/system/roles")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleMapper roleMapper;

    @Operation(summary = "角色列表")
    @GetMapping
    public Result<List<SysRole>> list() {
        return Result.ok(roleMapper.selectList(null));
    }
}