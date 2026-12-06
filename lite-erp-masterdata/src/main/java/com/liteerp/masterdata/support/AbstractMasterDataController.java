package com.liteerp.masterdata.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.api.ImportResult;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.audit.AuditLog;
import com.liteerp.framework.excel.ExcelUtils;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 主数据通用 Controller：五张主数据表的增删改查、导入、模板下载接口完全同构，只差路径与模块名。
 */
public abstract class AbstractMasterDataController<T extends CodedEntity,
        S extends AbstractMasterDataService<?, T>> {

    protected abstract S service();

    /** 仅用于接口描述文案 */
    protected abstract String moduleName();

    @Operation(summary = "分页查询")
    @GetMapping
    public Result<PageResult<T>> page(PageQuery query) {
        return Result.ok(service().pageData(query));
    }

    /**
     * 启用的候选列表，供单据页下拉选择。
     *
     * <p>历史实现返回全量，物料上万条时每个单据页进页面就把一万行拉进内存。
     * 现在支持 keyword 远程检索与 limit 截断；不传参时仍返回前 200 条，
     * 对旧调用方向后兼容。</p>
     */
    @Operation(summary = "启用列表，供单据下拉选择（支持 keyword 检索与 limit 截断）")
    @GetMapping("/list")
    public Result<List<T>> list(@RequestParam(required = false) String keyword,
                                @RequestParam(defaultValue = "200") int limit) {
        QueryWrapper<T> wrapper = new QueryWrapper<T>().eq("status", 1).orderByAsc("code");
        if (StringUtils.hasText(keyword)) {
            String kw = "%" + keyword.trim() + "%";
            wrapper.and(w -> w.like("code", kw).or().like("name", kw));
        }
        // limit 只取钳位后的整数，用户原串不进 SQL
        wrapper.last("limit " + Math.min(Math.max(limit, 1), 500));
        return Result.ok(service().list(wrapper));
    }

    @Operation(summary = "详情")
    @GetMapping("/{id}")
    public Result<T> detail(@PathVariable Long id) {
        return Result.ok(service().getById(id));
    }

    @Operation(summary = "新增或修改")
    @PostMapping
    @PreAuthorize("hasAuthority('md:edit')")
    @AuditLog(module = "主数据", action = "保存")
    public Result<Long> save(@Valid @RequestBody T entity) {
        return Result.ok(service().saveData(entity));
    }

    @Operation(summary = "删除")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('md:edit')")
    @AuditLog(module = "主数据", action = "删除")
    public Result<Void> delete(@PathVariable Long id) {
        service().deleteData(id);
        return Result.ok();
    }

    @Operation(summary = "Excel 批量导入（全量校验通过才写入）")
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('md:edit')")
    @AuditLog(module = "主数据", action = "Excel导入")
    public Result<ImportResult> importExcel(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "请选择要上传的 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx")) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "仅支持 .xlsx 格式，请用 Excel 另存为 xlsx 后重试");
        }
        return Result.ok(service().importExcel(file.getInputStream()));
    }

    @Operation(summary = "下载导入模板")
    @GetMapping("/import-template")
    public void importTemplate(HttpServletResponse response) throws IOException {
        String fileName = URLEncoder.encode(moduleName() + "导入模板.xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + fileName);
        ExcelUtils.writeTemplate(response.getOutputStream(), service().templateColumns());
    }
}