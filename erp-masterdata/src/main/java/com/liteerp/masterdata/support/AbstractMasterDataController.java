package com.liteerp.masterdata.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * 主数据通用 Controller：五张主数据表的增删改查接口完全同构，只差路径与模块名。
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

    @Operation(summary = "启用的全量列表，供单据下拉选择")
    @GetMapping("/list")
    public Result<List<T>> list() {
        return Result.ok(service().list(new QueryWrapper<T>().eq("status", 1).orderByAsc("code")));
    }

    @Operation(summary = "详情")
    @GetMapping("/{id}")
    public Result<T> detail(@PathVariable Long id) {
        return Result.ok(service().getById(id));
    }

    @Operation(summary = "新增或修改")
    @PostMapping
    @AuditLog(module = "主数据", action = "保存")
    public Result<Long> save(@Valid @RequestBody T entity) {
        return Result.ok(service().saveData(entity));
    }

    @Operation(summary = "删除")
    @DeleteMapping("/{id}")
    @AuditLog(module = "主数据", action = "删除")
    public Result<Void> delete(@PathVariable Long id) {
        service().deleteData(id);
        return Result.ok();
    }
}