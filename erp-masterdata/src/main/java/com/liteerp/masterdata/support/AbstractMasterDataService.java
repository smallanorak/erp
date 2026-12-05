package com.liteerp.masterdata.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.liteerp.common.api.ImportResult;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.excel.ExcelUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 主数据通用服务。
 *
 * <p>沉淀"编码唯一 / 分页检索 / 逻辑删除 / Excel 导入"四件公共事，
 * 新增一类主数据只需写实体、Mapper、检索条件和 {@link #buildFromRow}。</p>
 */
public abstract class AbstractMasterDataService<M extends BaseMapper<T>, T extends CodedEntity>
        extends ServiceImpl<M, T> {

    /** 子类声明自己的模糊检索字段 */
    protected abstract void keywordCondition(QueryWrapper<T> wrapper, String keyword);

    /** 子类把一行 Excel 转成实体；校验不通过抛 BizException（消息即行级错误） */
    protected abstract T buildFromRow(ExcelUtils.ExcelRow row);

    /** 子类声明导入模板的列 */
    public abstract List<ExcelUtils.Column> templateColumns();

    /** 删除前的引用校验钩子，默认不限制 */
    protected void beforeDelete(Long id) {
    }

    public PageResult<T> pageData(PageQuery query) {
        QueryWrapper<T> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getKeyword())) {
            keywordCondition(wrapper, query.getKeyword().trim());
        }
        wrapper.orderByDesc("created_at");
        return PageResult.of(page(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public Long saveData(T entity) {
        checkCodeUnique(entity);
        saveOrUpdate(entity);
        return entity.getId();
    }

    public void deleteData(Long id) {
        T entity = getById(id);
        if (entity == null) {
            throw BizException.of(ErrorCode.NOT_FOUND);
        }
        beforeDelete(id);
        // 逻辑删除不会释放唯一索引：如果只把 deleted 置 1，编码仍然占着坑，
        // 用户删掉一个建错的物料后想用同一个编码重建，会被告知"编码已存在"，
        // 而列表里又根本看不到它。所以删除时把编码改成 "<code>#<id>"：
        // 唯一索引让出来了，历史行还留在库里可供审计。
        if (StringUtils.hasText(entity.getCode())) {
            String code = entity.getCode();
            String suffix = "#" + id;
            int keep = Math.max(0, 60 - suffix.length());
            entity.setCode((code.length() > keep ? code.substring(0, keep) : code) + suffix);
            updateById(entity);
        }
        removeById(id);
    }

    /**
     * Excel 批量导入。
     *
     * <p>策略是"全量校验，全成功才写入"：任何一行有问题就整批拒绝并返回行号，
     * 让用户一次改完。这样不会出现"导了一半，不知道从哪接"的烂摊子。</p>
     */
    public ImportResult importExcel(InputStream in) {
        List<ExcelUtils.ExcelRow> rows;
        try {
            rows = ExcelUtils.read(in);
        } catch (IllegalArgumentException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, e.getMessage());
        } catch (IOException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "文件读取失败，请确认是 .xlsx 格式且未加密");
        }
        if (rows.isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "文件里没有可导入的数据（从第 2 行开始填写）");
        }

        Set<String> existingCodes = new HashSet<>();
        for (T item : list()) {
            existingCodes.add(item.getCode());
        }

        List<T> entities = new ArrayList<>();
        List<ImportResult.RowError> errors = new ArrayList<>();
        Set<String> codesInFile = new HashSet<>();

        for (ExcelUtils.ExcelRow row : rows) {
            try {
                T entity = buildFromRow(row);
                String code = entity.getCode();
                if (!StringUtils.hasText(code)) {
                    errors.add(new ImportResult.RowError(row.getRowNo(), "编码不能为空"));
                    continue;
                }
                if (!codesInFile.add(code)) {
                    errors.add(new ImportResult.RowError(row.getRowNo(), "编码 " + code + " 在本次文件中重复"));
                    continue;
                }
                if (existingCodes.contains(code)) {
                    errors.add(new ImportResult.RowError(row.getRowNo(), "编码 " + code + " 已存在于系统中"));
                    continue;
                }
                entities.add(entity);
            } catch (BizException e) {
                errors.add(new ImportResult.RowError(row.getRowNo(), e.getMessage()));
            } catch (RuntimeException e) {
                errors.add(new ImportResult.RowError(row.getRowNo(), "数据格式有误：" + e.getMessage()));
            }
        }

        if (!errors.isEmpty()) {
            return ImportResult.rejected(rows.size(), errors);
        }
        saveBatch(entities, 200);
        return ImportResult.committed(rows.size(), entities.size());
    }

    // ---------------- 行解析工具，供子类 buildFromRow 使用 ----------------

    /** 取必填单元格，空值直接报行级错误 */
    protected String required(ExcelUtils.ExcelRow row, String header) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
        }
        return value.trim();
    }

    /** 取可选文本 */
    protected String optional(ExcelUtils.ExcelRow row, String header) {
        String value = row.get(header);
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** 取数字列，可空；非数字报行级错误 */
    protected BigDecimal decimal(ExcelUtils.ExcelRow row, String header, boolean required) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            if (required) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
            }
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不是有效数字：" + value);
        }
    }

    /** 取 1/0 状态列，默认 1 启用 */
    protected Integer status(ExcelUtils.ExcelRow row) {
        String value = row.get("状态");
        if (!StringUtils.hasText(value)) {
            return 1;
        }
        String v = value.trim();
        return ("0".equals(v) || "停用".equals(v) || "禁用".equals(v)) ? 0 : 1;
    }

    private void checkCodeUnique(T entity) {
        QueryWrapper<T> wrapper = new QueryWrapper<>();
        wrapper.eq("code", entity.getCode());
        if (entity.getId() != null) {
            wrapper.ne("id", entity.getId());
        }
        if (count(wrapper) > 0) {
            throw BizException.of(ErrorCode.MASTER_DATA_DUPLICATE, "编码 " + entity.getCode() + " 已存在");
        }
    }
}