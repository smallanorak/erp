package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.system.service.SysSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 系统参数。公司抬头、打印页脚、默认仓库、效期预警天数等都在这里配，
 * 改一个公司名不需要重新打包。
 */
@Tag(name = "45-系统设置")
@RestController
@RequestMapping("/api/system/settings")
@RequiredArgsConstructor
public class SysSettingController {

    private final SysSettingService settingService;

    @Operation(summary = "读取全部参数（含默认值兜底）")
    @GetMapping
    public Result<Map<String, String>> all() {
        Map<String, String> values = settingService.all();
        values.putIfAbsent(SysSettingService.COMPANY_NAME, "LiteERP");
        values.putIfAbsent(SysSettingService.PRINT_FOOTER, "LiteERP · 开源进销存");
        values.putIfAbsent(SysSettingService.EXPIRY_WARN_DAYS, "30");
        values.putIfAbsent(SysSettingService.DIGEST_ENABLED, "false");
        values.putIfAbsent(SysSettingService.DIGEST_CHANNEL, "auto");
        values.putIfAbsent(SysSettingService.DIGEST_WEBHOOK, "");
        return Result.ok(values);
    }

    @Operation(summary = "批量保存参数")
    @PutMapping
    @PreAuthorize("hasAuthority('sys:setting')")
    @AuditLog(module = "系统", action = "修改系统参数")
    public Result<Void> save(@RequestBody Map<String, String> values) {
        settingService.saveAll(values);
        return Result.ok();
    }
}