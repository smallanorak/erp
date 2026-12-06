package com.liteerp.workflow.controller;

import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.workflow.dto.WfDefinitionRequest;
import com.liteerp.workflow.dto.WfDefinitionVO;
import com.liteerp.workflow.service.WfDefinitionService;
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

import java.util.List;
import java.util.Map;

/**
 * 流程配置。只有持有 {@code wf:config} 的人能改，普通申请人和审批人不需要进这个页面。
 */
@Tag(name = "05-审批流程配置")
@RestController
@RequestMapping("/api/workflow/definitions")
@RequiredArgsConstructor
public class WfDefinitionController {

    private final WfDefinitionService definitionService;

    @Operation(summary = "流程列表（含节点）")
    @GetMapping
    @PreAuthorize("hasAuthority('wf:config')")
    public Result<List<WfDefinitionVO>> list() {
        return Result.ok(definitionService.list());
    }

    @Operation(summary = "可配置的业务类型（已占用的不返回）")
    @GetMapping("/biz-types")
    @PreAuthorize("hasAuthority('wf:config')")
    public Result<List<Map<String, String>>> bizTypes(
            @RequestParam(required = false) Long excludeDefId) {
        return Result.ok(definitionService.bizTypes(excludeDefId).stream()
                .map(t -> Map.of("code", t.name(), "label", t.getLabel()))
                .toList());
    }

    @Operation(summary = "流程详情")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('wf:config')")
    public Result<WfDefinitionVO> detail(@PathVariable Long id) {
        return Result.ok(definitionService.detail(id));
    }

    @Operation(summary = "新增或修改流程（节点整体替换）")
    @PostMapping
    @PreAuthorize("hasAuthority('wf:config')")
    @AuditLog(module = "审批", action = "保存审批流程")
    public Result<Long> save(@Valid @RequestBody WfDefinitionRequest request) {
        return Result.ok(definitionService.save(request));
    }

    @Operation(summary = "启用/停用流程")
    @PostMapping("/{id}/toggle")
    @PreAuthorize("hasAuthority('wf:config')")
    @AuditLog(module = "审批", action = "启停审批流程")
    public Result<Void> toggle(@PathVariable Long id, @RequestParam Integer enabled) {
        definitionService.toggle(id, enabled);
        return Result.ok();
    }

    @Operation(summary = "删除流程")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('wf:config')")
    @AuditLog(module = "审批", action = "删除审批流程")
    public Result<Void> remove(@PathVariable Long id) {
        definitionService.remove(id);
        return Result.ok();
    }
}