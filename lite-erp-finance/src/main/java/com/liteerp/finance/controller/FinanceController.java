package com.liteerp.finance.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.common.api.ImportResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.finance.dto.SettlementRequest;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.entity.FinInvoice;
import com.liteerp.finance.entity.FinSettlement;
import com.liteerp.finance.entity.FinSettlementItem;
import com.liteerp.finance.service.ArApService;
import com.liteerp.finance.service.InvoiceService;
import com.liteerp.finance.service.OpeningArApService;
import com.liteerp.finance.service.ReportService;
import com.liteerp.finance.service.SettlementService;
import com.liteerp.finance.service.StatementService;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.framework.excel.ExcelExporter;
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
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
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
    private final InvoiceService invoiceService;
    private final ReportService reportService;
    private final StatementService statementService;

    /** Excel 单元格允许空值：List.of 遇到 null 会直接抛异常，导出报表时字段为空很常见 */
    private static List<Object> cells(Object... values) {
        return new ArrayList<>(Arrays.asList(values));
    }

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

    // ---------------- 对账单 ----------------

    @Operation(summary = "导出应收应付台账")
    @GetMapping("/arap/export")
    public void exportArAp(ArApService.ArApQuery query, HttpServletResponse response) {
        ExcelExporter.send(response, "应收应付台账", "台账",
                List.of("单号", "类型", "往来单位", "来源单号", "价税合计", "不含税", "税额",
                        "已核销", "未结余额", "状态", "业务日期", "到期日"),
                arApService.exportRows(query));
    }

    @Operation(summary = "客户/供应商对账单")
    @GetMapping("/arap/statement")
    public Result<Map<String, Object>> statement(@RequestParam(defaultValue = "AR") String type,
                                                 @RequestParam Long partnerId,
                                                 @RequestParam(required = false) String startDate,
                                                 @RequestParam(required = false) String endDate) {
        return Result.ok(statementService.statement(type, partnerId, startDate, endDate));
    }

    // ---------------- 发票台账 ----------------

    @Operation(summary = "发票分页")
    @GetMapping("/invoices")
    public Result<PageResult<FinInvoice>> invoices(InvoiceService.InvoiceQuery query) {
        return Result.ok(invoiceService.page(query));
    }

    @Operation(summary = "发票详情（含勾稽明细）")
    @GetMapping("/invoices/{id}")
    public Result<Map<String, Object>> invoiceDetail(@PathVariable Long id) {
        return Result.ok(invoiceService.detail(id));
    }

    @Operation(summary = "登记发票")
    @PostMapping("/invoices")
    @PreAuthorize("hasAuthority('fin:invoice')")
    @AuditLog(module = "财务", action = "登记发票")
    public Result<Long> saveInvoice(@RequestBody InvoiceService.InvoiceRequest request) {
        return Result.ok(invoiceService.save(request));
    }

    @Operation(summary = "删除发票")
    @org.springframework.web.bind.annotation.DeleteMapping("/invoices/{id}")
    @PreAuthorize("hasAuthority('fin:invoice')")
    @AuditLog(module = "财务", action = "删除发票")
    public Result<Void> deleteInvoice(@PathVariable Long id) {
        invoiceService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "可勾稽单据推荐")
    @GetMapping("/invoices/{id}/candidates")
    public Result<List<Map<String, Object>>> invoiceCandidates(@PathVariable Long id) {
        return Result.ok(invoiceService.candidates(id));
    }

    @Operation(summary = "票单勾稽")
    @PostMapping("/invoices/match")
    @PreAuthorize("hasAuthority('fin:invoice')")
    @AuditLog(module = "财务", action = "票单勾稽")
    public Result<Void> matchInvoice(@RequestBody InvoiceService.MatchRequest request) {
        invoiceService.match(request);
        return Result.ok();
    }

    @Operation(summary = "取消勾稽")
    @PostMapping("/invoices/links/{linkId}/remove")
    @PreAuthorize("hasAuthority('fin:invoice')")
    @AuditLog(module = "财务", action = "取消票单勾稽")
    public Result<Void> unmatchInvoice(@PathVariable Long linkId) {
        invoiceService.unmatch(linkId);
        return Result.ok();
    }

    @Operation(summary = "差异清单（未开票单据 / 未对单发票）")
    @GetMapping("/invoices/discrepancies")
    public Result<Map<String, Object>> invoiceDiscrepancies() {
        return Result.ok(invoiceService.discrepancies());
    }

    // ---------------- 经营报表 ----------------

    @Operation(summary = "老板看板：销售额 / 毛利 / 应收应付 / 库存")
    @GetMapping("/reports/overview")
    public Result<Map<String, Object>> reportOverview(@RequestParam(required = false) String startDate,
                                                      @RequestParam(required = false) String endDate) {
        return Result.ok(reportService.overview(startDate, endDate));
    }

    @Operation(summary = "毛利报表（按客户 / 物料）")
    @GetMapping("/reports/gross-profit")
    public Result<List<Map<String, Object>>> grossProfit(
            @RequestParam(defaultValue = "customer") String groupBy,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return Result.ok(reportService.grossProfit(groupBy, startDate, endDate));
    }

    @Operation(summary = "库存周转")
    @GetMapping("/reports/turnover")
    public Result<List<Map<String, Object>>> turnover(@RequestParam(required = false) String startDate,
                                                      @RequestParam(required = false) String endDate) {
        return Result.ok(reportService.inventoryTurnover(startDate, endDate));
    }

    @Operation(summary = "采购价格趋势")
    @GetMapping("/reports/price-trend")
    public Result<List<Map<String, Object>>> priceTrend(@RequestParam(required = false) Long materialId,
                                                        @RequestParam(required = false) String startDate,
                                                        @RequestParam(required = false) String endDate) {
        return Result.ok(reportService.priceTrend(materialId, startDate, endDate));
    }

    @Operation(summary = "库龄分析：按先进先出摊销的库存账龄分档")
    @GetMapping("/reports/inventory-aging")
    public Result<Map<String, Object>> inventoryAging() {
        return Result.ok(reportService.inventoryAging());
    }

    @Operation(summary = "月度经营趋势：近 N 个月销售额 / 成本 / 毛利")
    @GetMapping("/reports/trend")
    public Result<List<Map<String, Object>>> monthlyTrend(
            @RequestParam(required = false) Integer months) {
        return Result.ok(reportService.monthlyTrend(months));
    }

    // ---------------- 报表导出 ----------------
    //
    // 报表注定要被转发：老板发到微信群、财务贴进月报。所以口径必须跟着文件走，
    // 否则拿到 Excel 的人只能靠猜"这个毛利含不含运费"。

    @Operation(summary = "导出经营看板")
    @PreAuthorize("hasAuthority('rpt:view')")
    @GetMapping("/reports/overview/export")
    public void exportOverview(@RequestParam(required = false) String startDate,
                               @RequestParam(required = false) String endDate,
                               HttpServletResponse response) {
        Map<String, Object> r = reportService.overview(startDate, endDate);
        List<List<Object>> rows = new ArrayList<>();
        rows.add(cells("统计区间", r.get("startDate") + " ~ " + r.get("endDate")));
        rows.add(cells("销售额（含税）", r.get("salesAmount")));
        rows.add(cells("销售成本", r.get("salesCost")));
        rows.add(cells("毛利", r.get("grossProfit")));
        rows.add(cells("毛利率（%）", r.get("grossRate")));
        rows.add(cells("销售单数", r.get("salesDocCount")));
        rows.add(cells("销售退货金额", r.get("returnAmount")));
        rows.add(cells("采购金额（含税）", r.get("purchaseAmount")));
        rows.add(cells("采购单数", r.get("purchaseDocCount")));
        rows.add(cells("应收余额", r.get("receivable")));
        rows.add(cells("应付余额", r.get("payable")));
        rows.add(cells("库存金额（移动加权平均）", r.get("stockAmount")));
        rows.add(cells("逾期应收", r.get("overdueReceivable")));
        rows.add(cells("", ""));
        rows.add(cells("口径说明", "销售额/成本均含税；毛利 = 销售额 − 销售成本；"
                + "应收应付为未结清余额；库存金额按移动加权平均单价计算"));
        ExcelExporter.send(response, "经营看板-" + LocalDate.now(), "经营看板",
                List.of("指标", "数值"), rows);
    }

    @Operation(summary = "导出毛利报表")
    @PreAuthorize("hasAuthority('rpt:view')")
    @GetMapping("/reports/gross-profit/export")
    public void exportGrossProfit(@RequestParam(defaultValue = "customer") String groupBy,
                                  @RequestParam(required = false) String startDate,
                                  @RequestParam(required = false) String endDate,
                                  HttpServletResponse response) {
        List<Map<String, Object>> data = reportService.grossProfit(groupBy, startDate, endDate);
        boolean byMaterial = "material".equals(groupBy);
        List<String> headers = byMaterial
                ? List.of("物料编码", "物料名称", "数量", "销售额", "成本", "毛利", "毛利率（%）")
                : List.of("客户", "单据数", "销售额", "成本", "毛利", "毛利率（%）");
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : data) {
            List<Object> line = new ArrayList<>();
            if (byMaterial) {
                line.add(row.get("code"));
            }
            line.add(row.get("name"));
            if (byMaterial) {
                line.add(row.get("qty"));
            } else {
                line.add(row.get("docCount"));
            }
            line.add(row.get("salesAmount"));
            line.add(row.get("costAmount"));
            line.add(row.get("grossProfit"));
            line.add(row.get("grossRate"));
            rows.add(line);
        }
        rows.add(cells("口径说明：销售额与成本均含税，毛利率 = 毛利 ÷ 销售额"));
        ExcelExporter.send(response, "毛利报表-" + LocalDate.now(), "毛利",
                headers, rows);
    }

    @Operation(summary = "导出库存周转")
    @PreAuthorize("hasAuthority('rpt:view')")
    @GetMapping("/reports/turnover/export")
    public void exportTurnover(@RequestParam(required = false) String startDate,
                               @RequestParam(required = false) String endDate,
                               HttpServletResponse response) {
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : reportService.inventoryTurnover(startDate, endDate)) {
            rows.add(cells(
                    row.get("code"), row.get("name"),
                    row.get("outQty"), row.get("outCost"),
                    row.get("stockQty"), row.get("stockAmount"),
                    row.get("turnoverDays") == null ? "无出库" : row.get("turnoverDays"),
                    Boolean.TRUE.equals(row.get("idle")) ? "积压" : ""));
        }
        rows.add(cells("口径说明：周转天数 = 期末库存金额 ÷ 日均出库成本；标记「积压」表示区间内零出库"));
        ExcelExporter.send(response, "库存周转-" + LocalDate.now(), "周转",
                List.of("物料编码", "物料名称", "出库数量", "出库成本",
                        "期末库存数量", "期末库存金额", "周转天数", "提示"), rows);
    }

    @Operation(summary = "导出采购价格趋势")
    @PreAuthorize("hasAuthority('rpt:view')")
    @GetMapping("/reports/price-trend/export")
    public void exportPriceTrend(@RequestParam(required = false) Long materialId,
                                 @RequestParam(required = false) String startDate,
                                 @RequestParam(required = false) String endDate,
                                 HttpServletResponse response) {
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : reportService.priceTrend(materialId, startDate, endDate)) {
            rows.add(cells(row.get("code"), row.get("name"), row.get("bizMonth"),
                    row.get("qty"), row.get("amount"),
                    row.get("avgPrice"), row.get("minPrice"), row.get("maxPrice")));
        }
        rows.add(cells("口径说明：按入库单的实际入库日期归月，单价为主单位口径"));
        ExcelExporter.send(response, "采购价格趋势-" + LocalDate.now(), "价格趋势",
                List.of("物料编码", "物料名称", "月份", "入库数量", "入库金额",
                        "平均单价", "最低单价", "最高单价"), rows);
    }
}