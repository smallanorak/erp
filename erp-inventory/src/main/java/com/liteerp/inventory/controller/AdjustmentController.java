package com.liteerp.inventory.controller;

import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.inventory.dto.AdjustmentRequest;
import com.liteerp.inventory.entity.InvAdjustment;
import com.liteerp.inventory.service.AdjustmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "33-库存调整")
@RestController
@RequestMapping("/api/inv/adjustments")
@RequiredArgsConstructor
public class AdjustmentController {

    private final AdjustmentService adjustmentService;

    @Operation(summary = "调整单分页")
    @GetMapping
    public Result<PageResult<InvAdjustment>> page(AdjustmentService.AdjustmentQuery query) {
        return Result.ok(adjustmentService.page(query));
    }

    @Operation(summary = "调整单详情")
    @GetMapping("/{id}")
    public Result<AdjustmentService.AdjustmentDetail> detail(@PathVariable Long id) {
        return Result.ok(adjustmentService.detail(id));
    }

    @Operation(summary = "新建调整单（盘盈/盘亏）")
    @PostMapping
    @PreAuthorize("hasAuthority('inv:adjust')")
    @AuditLog(module = "库存", action = "新建库存调整单")
    public Result<Long> create(@Valid @RequestBody AdjustmentRequest request) {
        return Result.ok(adjustmentService.create(request));
    }

    @Operation(summary = "确认过账（联动库存与成本）")
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('inv:adjust')")
    @AuditLog(module = "库存", action = "库存调整过账")
    public Result<Void> confirm(@PathVariable Long id) {
        adjustmentService.confirm(id);
        return Result.ok();
    }

    @Operation(summary = "作废（仅草稿）")
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('inv:adjust')")
    @AuditLog(module = "库存", action = "作废库存调整单")
    public Result<Void> cancel(@PathVariable Long id) {
        adjustmentService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "红冲已过账的调整单")
    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('inv:adjust')")
    @AuditLog(module = "库存", action = "红冲库存调整单")
    public Result<Void> reverse(@PathVariable Long id,
                                @RequestParam(required = false) String reason) {
        adjustmentService.reverse(id, reason);
        return Result.ok();
    }
}