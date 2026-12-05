package com.liteerp.inventory.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.inventory.entity.InvTransfer;
import com.liteerp.inventory.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仓库调拨接口。
 *
 * <p>调拨在账上不产生损益，只改变库存分布（源仓减、目标仓加，金额严格相等）。
 * 权限码 {@code inv:transfer} 单独授权，因为它是"把货从一个仓搬到另一个仓"，
 * 与盘盈盘亏的职责不同。</p>
 */
@Tag(name = "33-仓库调拨")
@RestController
@RequestMapping("/api/inv/transfers")
@RequiredArgsConstructor
public class InvTransferController {

    private final TransferService transferService;

    @Operation(summary = "调拨单分页")
    @GetMapping
    public Result<PageResult<InvTransfer>> page(PageQuery query,
                                                @RequestParam(required = false) String status) {
        return Result.ok(transferService.page(query, status));
    }

    @Operation(summary = "调拨单详情")
    @GetMapping("/{id}")
    public Result<TransferService.TransferDetail> detail(@PathVariable Long id) {
        return Result.ok(transferService.detail(id));
    }

    @Operation(summary = "保存调拨单（草稿）")
    @PostMapping
    @PreAuthorize("hasAuthority('inv:transfer')")
    @AuditLog(module = "库存", action = "保存调拨单")
    public Result<Long> save(@RequestBody TransferService.TransferRequest request) {
        return Result.ok(transferService.save(request));
    }

    @Operation(summary = "修改调拨单（仅草稿）")
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('inv:transfer')")
    @AuditLog(module = "库存", action = "修改调拨单")
    public Result<Long> update(@PathVariable Long id,
                               @RequestBody TransferService.TransferRequest request) {
        request.setId(id);
        return Result.ok(transferService.save(request));
    }

    @Operation(summary = "确认调拨（源仓出、目标仓入）")
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('inv:transfer')")
    @AuditLog(module = "库存", action = "确认调拨")
    public Result<Void> confirm(@PathVariable Long id) {
        transferService.confirm(id);
        return Result.ok();
    }

    @Operation(summary = "红冲调拨单")
    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('inv:transfer')")
    @AuditLog(module = "库存", action = "红冲调拨单")
    public Result<Void> reverse(@PathVariable Long id,
                                @RequestParam(required = false) String reason) {
        transferService.reverse(id, reason);
        return Result.ok();
    }

    @Operation(summary = "作废调拨单")
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('inv:transfer')")
    @AuditLog(module = "库存", action = "作废调拨单")
    public Result<Void> cancel(@PathVariable Long id) {
        transferService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "删除调拨单")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('inv:transfer')")
    @AuditLog(module = "库存", action = "删除调拨单")
    public Result<Void> delete(@PathVariable Long id) {
        transferService.delete(id);
        return Result.ok();
    }
}