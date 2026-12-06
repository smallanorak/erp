package com.liteerp.workflow.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.workflow.dto.WfInstanceDetail;
import com.liteerp.workflow.entity.WfInstance;
import com.liteerp.workflow.service.WfEngineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 我发起的审批 + 单据上的审批进度。
 */
@Tag(name = "07-审批实例")
@RestController
@RequestMapping("/api/workflow/instances")
@RequiredArgsConstructor
public class WfInstanceController {

    private final WfEngineService engineService;

    @Operation(summary = "我提交的审批")
    @GetMapping
    public Result<PageResult<WfInstance>> mine(PageQuery query,
                                               @RequestParam(required = false) String status) {
        return Result.ok(engineService.myInstances(query, status));
    }

    @Operation(summary = "审批详情（实例 + 流转记录）")
    @GetMapping("/{id}")
    public Result<WfInstanceDetail> detail(@PathVariable Long id) {
        return Result.ok(engineService.detail(id));
    }

    @Operation(summary = "按单据查审批进度（无实例或无权查看返回空）")
    @GetMapping("/by-biz")
    public Result<WfInstance> byBiz(@RequestParam String bizType, @RequestParam Long bizId) {
        return Result.ok(engineService.instanceOfVisible(bizType, bizId));
    }

    @Operation(summary = "撤回自己提交的审批")
    @PostMapping("/{id}/withdraw")
    @AuditLog(module = "审批", action = "撤回审批")
    public Result<Void> withdraw(@PathVariable Long id) {
        engineService.withdraw(id);
        return Result.ok();
    }
}