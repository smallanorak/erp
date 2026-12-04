package com.liteerp.masterdata.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import org.springframework.util.StringUtils;

/**
 * 主数据通用服务。
 *
 * <p>沉淀"编码唯一 / 分页检索 / 逻辑删除"三件公共事，
 * 新增一类主数据只需写实体、Mapper 和检索条件。</p>
 */
public abstract class AbstractMasterDataService<M extends BaseMapper<T>, T extends CodedEntity>
        extends ServiceImpl<M, T> {

    /** 子类声明自己的模糊检索字段 */
    protected abstract void keywordCondition(QueryWrapper<T> wrapper, String keyword);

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
        if (getById(id) == null) {
            throw BizException.of(ErrorCode.NOT_FOUND);
        }
        beforeDelete(id);
        removeById(id);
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