package com.liteerp.sales.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.sales.dto.SalesOrderDetail;
import com.liteerp.sales.dto.SalesOrderRequest;
import com.liteerp.sales.dto.SalesShipmentDetail;
import com.liteerp.sales.dto.SalesShipmentRequest;
import com.liteerp.sales.entity.SalOrder;
import com.liteerp.sales.entity.SalShipment;
import com.liteerp.sales.service.SalesOrderService;
import com.liteerp.sales.service.SalesShipmentService;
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

/**
 * 销售接口。权限码与采购对称：订单 {@code sal:order}、出库 {@code sal:shipment}、
 * 红冲 {@code sal:reverse}——红冲会按原成本回补库存并作废应收，必须单独授权。
 */
@Tag(name = "32-销售")
@RestController
@RequestMapping("/api/sal")
@RequiredArgsConstructor
public class SalesController {

    private final SalesOrderService orderService;
    private final SalesShipmentService shipmentService;

    @Operation(summary = "销售订单分页")
    @GetMapping("/orders")
    public Result<PageResult<SalOrder>> orders(PageQuery query,
                                               @RequestParam(required = false) String status) {
        return Result.ok(orderService.page(query, status));
    }

    @Operation(summary = "销售订单详情")
    @GetMapping("/orders/{id}")
    public Result<SalesOrderDetail> orderDetail(@PathVariable Long id) {
        return Result.ok(orderService.detail(id));
    }

    @Operation(summary = "保存销售订单（草稿）")
    @PostMapping("/orders")
    @PreAuthorize("hasAuthority('sal:order')")
    @AuditLog(module = "销售", action = "保存销售订单")
    public Result<Long> saveOrder(@Valid @RequestBody SalesOrderRequest request) {
        return Result.ok(orderService.save(request));
    }

    @Operation(summary = "确认销售订单")
    @PostMapping("/orders/{id}/confirm")
    @PreAuthorize("hasAuthority('sal:order')")
    @AuditLog(module = "销售", action = "确认销售订单")
    public Result<Void> confirmOrder(@PathVariable Long id) {
        orderService.confirm(id);
        return Result.ok();
    }

    @Operation(summary = "关闭销售订单")
    @PostMapping("/orders/{id}/close")
    @PreAuthorize("hasAuthority('sal:order')")
    @AuditLog(module = "销售", action = "关闭销售订单")
    public Result<Void> closeOrder(@PathVariable Long id) {
        orderService.close(id);
        return Result.ok();
    }

    @Operation(summary = "作废销售订单")
    @PostMapping("/orders/{id}/cancel")
    @PreAuthorize("hasAuthority('sal:order')")
    @AuditLog(module = "销售", action = "作废销售订单")
    public Result<Void> cancelOrder(@PathVariable Long id) {
        orderService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "删除销售订单")
    @DeleteMapping("/orders/{id}")
    @PreAuthorize("hasAuthority('sal:order')")
    @AuditLog(module = "销售", action = "删除销售订单")
    public Result<Void> deleteOrder(@PathVariable Long id) {
        orderService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "出库单分页")
    @GetMapping("/shipments")
    public Result<PageResult<SalShipment>> shipments(PageQuery query,
                                                     @RequestParam(required = false) String status) {
        return Result.ok(shipmentService.page(query, status));
    }

    @Operation(summary = "出库单详情")
    @GetMapping("/shipments/{id}")
    public Result<SalesShipmentDetail> shipmentDetail(@PathVariable Long id) {
        return Result.ok(shipmentService.detail(id));
    }

    @Operation(summary = "保存出库单（草稿）")
    @PostMapping("/shipments")
    @PreAuthorize("hasAuthority('sal:shipment')")
    @AuditLog(module = "销售", action = "保存出库单")
    public Result<Long> saveShipment(@Valid @RequestBody SalesShipmentRequest request) {
        return Result.ok(shipmentService.save(request));
    }

    @Operation(summary = "确认出库（联动库存与应收）")
    @PostMapping("/shipments/{id}/confirm")
    @PreAuthorize("hasAuthority('sal:shipment')")
    @AuditLog(module = "销售", action = "确认出库")
    public Result<Void> confirmShipment(@PathVariable Long id) {
        shipmentService.confirm(id);
        return Result.ok();
    }

    @Operation(summary = "红冲已确认的出库单（反向库存 + 作废应收）")
    @PostMapping("/shipments/{id}/reverse")
    @PreAuthorize("hasAuthority('sal:reverse')")
    @AuditLog(module = "销售", action = "红冲出库单")
    public Result<Void> reverseShipment(@PathVariable Long id,
                                        @RequestParam(required = false) String reason) {
        shipmentService.reverse(id, reason);
        return Result.ok();
    }

    @Operation(summary = "作废出库单")
    @PostMapping("/shipments/{id}/cancel")
    @PreAuthorize("hasAuthority('sal:shipment')")
    @AuditLog(module = "销售", action = "作废出库单")
    public Result<Void> cancelShipment(@PathVariable Long id) {
        shipmentService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "删除出库单")
    @DeleteMapping("/shipments/{id}")
    @PreAuthorize("hasAuthority('sal:shipment')")
    @AuditLog(module = "销售", action = "删除出库单")
    public Result<Void> deleteShipment(@PathVariable Long id) {
        shipmentService.delete(id);
        return Result.ok();
    }
}