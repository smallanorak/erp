package com.liteerp.finance.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.common.api.ImportResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.finance.dto.SettlementRequest;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.entity.FinSettlement;
import com.liteerp.finance.entity.FinSettlementItem;
import com.liteerp.finance.service.ArApService;
import com.liteerp.finance.service.OpeningArApService;
import com.liteerp.finance.service.SettlementService;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.framework.excel.ExcelUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@Tag(name = "41-往来账")
@RestController
@RequestMapping("/api/fin")
@RequiredArgsConstructor
public class FinanceController {

    private final ArApService arApService;
    private final SettlementService settlementService;
    private final OpeningArApService openingService;

    @Operation(summary = "应收应付分页")
    @GetMapping("/arap")
    public Result<PageResult<FinArAp>> arap(ArApService.ArApQuery query) {
        return Result.ok(arApService.page(query));
    }

    @Operation(summary = "账龄分档（按业务日期，四档未结余额）")
    @GetMapping("/arap/aging")
    public Result<List<Map<String, Object>>> aging(@RequestParam(defaultValue = "AR") String type) {
        return Result.ok(arApService.aging(type));
    }

    @Operation(summary = "按往来单位汇总")
    @GetMapping("/arap/summary")
    public Result<List<Map<String, Object>>> summary(@RequestParam(defaultValue = "AR") String type) {
        return Result.ok(arApService.summaryByPartner(type));
    }

    @Operation(summary = "某单位的待核销单据")
    @GetMapping("/arap/open")
    public Result<List<FinArAp>> open(@RequestParam Long partnerId,
                                      @RequestParam(defaultValue = "AR") String type) {
        return Result.ok(arApService.openItems(partnerId, type));
    }

    @Operation(summary = "期初应收应付 Excel 导入（AR 客户 / AP 供应商）")
    @PostMapping("/arap/opening-import")
    @PreAuthorize("hasAuthority('fin:opening')")
    @AuditLog(module = "往来账", action = "期初往来账导入")
    public Result<ImportResult> openingImport(@RequestParam(defaultValue = "AR") String type,
                                               @RequestParam("file") MultipartFile file) throws IOException {
        checkExcel(file);
        return Result.ok(openingService.importOpening(file.getInputStream(), type));
    }

    @Operation(summary = "下载期初往来账导入模板")
    @GetMapping("/arap/opening-template")
    public void openingTemplate(@RequestParam(defaultValue = "AR") String type,
                                HttpServletResponse response) throws IOException {
        String label = "AR".equals(type) ? "应收" : "应付";
        String fileName = URLEncoder.encode("期初" + label + "导入模板.xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + fileName);
        ExcelUtils.writeTemplate(response.getOutputStream(), openingService.openingTemplateColumns(type));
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

    @Operation(summary = "新增收付款并核销")
    @PostMapping("/settlements")
    @PreAuthorize("hasAuthority('fin:settle')")
    @AuditLog(module = "往来账", action = "收付款核销")
    public Result<Long> settle(@Valid @RequestBody SettlementRequest request) {
        return Result.ok(settlementService.settle(request));
    }

    @Operation(summary = "反核销（撤销收付款单的全部核销）")
    @PostMapping("/settlements/{id}/reverse")
    @PreAuthorize("hasAuthority('fin:reverse')")
    @AuditLog(module = "往来账", action = "反核销")
    public Result<Void> reverseSettlement(@PathVariable Long id,
                                          @RequestParam(required = false) String reason) {
        settlementService.reverse(id, reason);
        return Result.ok();
    }

    @Operation(summary = "收付款单分页")
    @GetMapping("/settlements")
    public Result<PageResult<FinSettlement>> settlements(PageQuery query) {
        return Result.ok(settlementService.page(query));
    }

    @Operation(summary = "收付款核销明细")
    @GetMapping("/settlements/{id}/items")
    public Result<List<FinSettlementItem>> items(@PathVariable Long id) {
        return Result.ok(settlementService.itemsOf(id));
    }
}