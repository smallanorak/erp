package com.liteerp.inventory.controller;

import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.inventory.entity.InvTxn;
import com.liteerp.inventory.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "21-库存")
@RestController
@RequestMapping("/api/inv")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @Operation(summary = "库存余额分页")
    @GetMapping("/stocks")
    public Result<PageResult<InventoryService.StockRowVO>> stocks(InventoryService.StockQuery query) {
        return Result.ok(inventoryService.pageStock(query));
    }

    @Operation(summary = "低库存预警")
    @GetMapping("/stocks/warning")
    public Result<List<InventoryService.StockWarningVO>> warning(
            @RequestParam(defaultValue = "50") int limit) {
        return Result.ok(inventoryService.warningList(limit));
    }

    @Operation(summary = "出入库流水分页")
    @GetMapping("/txns")
    public Result<PageResult<InvTxn>> txns(InventoryService.TxnQuery query) {
        return Result.ok(inventoryService.pageTxn(query));
    }

    @Operation(summary = "库存看板指标")
    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        return Result.ok(inventoryService.summary());
    }
}