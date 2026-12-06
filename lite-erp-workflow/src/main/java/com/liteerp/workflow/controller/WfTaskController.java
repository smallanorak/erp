package com.liteerp.workflow.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.workflow.dto.WfActionRequest;
import com.liteerp.workflow.dto.WfTaskVO;
import com.liteerp.workflow.service.WfEngineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 待办与审批动作。
 *
 * <p>这里不加 {@code wf:approve} 的 {@code @PreAuthorize}：能批哪张单由流程节点决定，
 * 节点配了某个具体的人，那个人就该能操作，哪怕他只有普通员工权限。
 * 越权由引擎按 assignee 校验——"是不是指派给我的待办"比"有没有某个权限码"更准确。</p>
 */
@Tag(name = "06-审批待办")
@RestController
@RequestMapping("/api/workflow/tasks")
@RequiredArgsConstructor
public class WfTaskController {

    private final WfEngineService engineService;

    @Operation(summary = "待我审批")
    @GetMapping("/pending")
    public Result<PageResult<WfTaskVO>> pending(PageQuery query) {
        return Result.ok(engineService.myPending(query));
    }

    @Operation(summary = "我已处理的")
    @GetMapping("/handled")
    public Result<PageResult<WfTaskVO>> handled(PageQuery query) {
        return Result.ok(engineService.myHandled(query));
    }

    @Operation(summary = "待办条数（侧边栏红点）")
    @GetMapping("/pending-count")
    public Result<Long> pendingCount() {
        return Result.ok(engineService.pendingCount());
    }

    @Operation(summary = "审批通过")
    @PostMapping("/{id}/approve")
    @AuditLog(module = "审批", action = "审批通过")
    public Result<Void> approve(@PathVariable Long id, @RequestBody(required = false) WfActionRequest request) {
        engineService.approve(id, request == null ? null : request.getComment());
        return Result.ok();
    }

    @Operation(summary = "审批驳回（默认退回上一节点，mode=INITIATOR 打回整单）")
    @PostMapping("/{id}/reject")
    @AuditLog(module = "审批", action = "审批驳回")
    public Result<Void> reject(@PathVariable Long id, @RequestBody(required = false) WfActionRequest request) {
        engineService.reject(id, request == null ? null : request.getComment(),
                request == null ? null : request.getMode());
        return Result.ok();
    }
}