package com.liteerp.purchase.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.purchase.dto.PurchaseOrderDetail;
import com.liteerp.purchase.dto.PurchaseOrderRequest;
import com.liteerp.purchase.dto.PurchaseReceiptDetail;
import com.liteerp.purchase.dto.PurchaseReceiptRequest;
import com.liteerp.purchase.entity.PurOrder;
import com.liteerp.purchase.entity.PurReceipt;
import com.liteerp.purchase.service.PurchaseOrderService;
import com.liteerp.purchase.service.PurchaseReceiptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "31-采购")
@RestController
@RequestMapping("/api/pur")
@RequiredArgsConstructor
public class PurchaseController {

    private final PurchaseOrderService orderService;
    private final PurchaseReceiptService receiptService;

    // ---------------- 采购订单 ----------------

    @Operation(summary = "采购订单分页")
    @GetMapping("/orders")
    public Result<PageResult<PurOrder>> orders(PageQuery query,
                                               @RequestParam(required = false) String status) {
        return Result.ok(orderService.page(query, status));
    }

    @Operation(summary = "采购订单详情")
    @GetMapping("/orders/{id}")
    public Result<PurchaseOrderDetail> orderDetail(@PathVariable Long id) {
        return Result.ok(orderService.detail(id));
    }

    @Operation(summary = "保存采购订单（草稿）")
    @PostMapping("/orders")
    @AuditLog(module = "采购", action = "保存采购订单")
    public Result<Long> saveOrder(@Valid @RequestBody PurchaseOrderRequest request) {
        return Result.ok(orderService.save(request));
    }

    @Operation(summary = "确认采购订单")
    @PostMapping("/orders/{id}/confirm")
    @AuditLog(module = "采购", action = "确认采购订单")
    public Result<Void> confirmOrder(@PathVariable Long id) {
        orderService.confirm(id);
        return Result.ok();
    }

    @Operation(summary = "关闭采购订单")
    @PostMapping("/orders/{id}/close")
    @AuditLog(module = "采购", action = "关闭采购订单")
    public Result<Void> closeOrder(@PathVariable Long id) {
        orderService.close(id);
        return Result.ok();
    }

    @Operation(summary = "作废采购订单")
    @PostMapping("/orders/{id}/cancel")
    @AuditLog(module = "采购", action = "作废采购订单")
    public Result<Void> cancelOrder(@PathVariable Long id) {
        orderService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "删除采购订单")
    @DeleteMapping("/orders/{id}")
    @AuditLog(module = "采购", action = "删除采购订单")
    public Result<Void> deleteOrder(@PathVariable Long id) {
        orderService.delete(id);
        return Result.ok();
    }

    // ---------------- 采购入库 ----------------

    @Operation(summary = "入库单分页")
    @GetMapping("/receipts")
    public Result<PageResult<PurReceipt>> receipts(PageQuery query,
                                                   @RequestParam(required = false) String status) {
        return Result.ok(receiptService.page(query, status));
    }

    @Operation(summary = "入库单详情")
    @GetMapping("/receipts/{id}")
    public Result<PurchaseReceiptDetail> receiptDetail(@PathVariable Long id) {
        return Result.ok(receiptService.detail(id));
    }

    @Operation(summary = "保存入库单（草稿）")
    @PostMapping("/receipts")
    @AuditLog(module = "采购", action = "保存入库单")
    public Result<Long> saveReceipt(@Valid @RequestBody PurchaseReceiptRequest request) {
        return Result.ok(receiptService.save(request));
    }

    @Operation(summary = "确认入库（联动库存与应付）")
    @PostMapping("/receipts/{id}/confirm")
    @AuditLog(module = "采购", action = "确认入库")
    public Result<Void> confirmReceipt(@PathVariable Long id) {
        receiptService.confirm(id);
        return Result.ok();
    }

    @Operation(summary = "红冲已确认的入库单（反向库存 + 作废应付）")
    @PostMapping("/receipts/{id}/reverse")
    @AuditLog(module = "采购", action = "红冲入库单")
    public Result<Void> reverseReceipt(@PathVariable Long id,
                                       @RequestParam(required = false) String reason) {
        receiptService.reverse(id, reason);
        return Result.ok();
    }

    @Operation(summary = "作废入库单")
    @PostMapping("/receipts/{id}/cancel")
    @AuditLog(module = "采购", action = "作废入库单")
    public Result<Void> cancelReceipt(@PathVariable Long id) {
        receiptService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "删除入库单")
    @DeleteMapping("/receipts/{id}")
    @AuditLog(module = "采购", action = "删除入库单")
    public Result<Void> deleteReceipt(@PathVariable Long id) {
        receiptService.delete(id);
        return Result.ok();
    }
}