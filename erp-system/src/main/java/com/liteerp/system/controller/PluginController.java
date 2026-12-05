package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import com.liteerp.common.plugin.ErpPlugin;
import com.liteerp.common.plugin.PluginRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 插件自检：让实施人员一眼看出"到底装了什么扩展"。
 */
@Tag(name = "47-插件")
@RestController
@RequestMapping("/api/system/plugins")
@RequiredArgsConstructor
public class PluginController {

    private final PluginRegistry pluginRegistry;

    @Operation(summary = "已加载插件列表")
    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ErpPlugin plugin : pluginRegistry.plugins()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", plugin.name());
            row.put("order", plugin.order());
            row.put("enabled", plugin.enabled());
            rows.add(row);
        }
        return Result.ok(rows);
    }
}