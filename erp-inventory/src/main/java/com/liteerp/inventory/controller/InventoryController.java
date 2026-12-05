package com.liteerp.inventory.controller;

import com.liteerp.common.api.ImportResult;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.inventory.entity.InvTxn;
import com.liteerp.inventory.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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

    @Operation(summary = "批次余量清单（按流水聚合，只返回余量不为 0 的批次）")
    @GetMapping("/batches")
    public Result<List<Map<String, Object>>> batches(@RequestParam(required = false) Long materialId,
                                                     @RequestParam(required = false) Long warehouseId,
                                                     @RequestParam(required = false) String keyword) {
        return Result.ok(inventoryService.batchStocks(materialId, warehouseId, keyword));
    }

    @Operation(summary = "期初库存 Excel 导入（仅限无库存的商品）")
    @PostMapping("/stocks/import")
    @PreAuthorize("hasAuthority('inv:adjust')")
    @AuditLog(module = "库存", action = "期初建账导入")
    public Result<ImportResult> importInitStock(@RequestParam("file") MultipartFile file) throws IOException {
        checkExcel(file);
        return Result.ok(inventoryService.importInitStock(file.getInputStream()));
    }

    @Operation(summary = "下载期初库存导入模板")
    @GetMapping("/stocks/import-template")
    public void importTemplate(HttpServletResponse response) throws IOException {
        String fileName = URLEncoder.encode("期初库存导入模板.xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + fileName);
        ExcelUtils.writeTemplate(response.getOutputStream(), inventoryService.initTemplateColumns());
    }

    private void checkExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "请选择要上传的 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx")) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "仅支持 .xlsx 格式，请用 Excel 另存为 xlsx 后重试");
        }
    }
}