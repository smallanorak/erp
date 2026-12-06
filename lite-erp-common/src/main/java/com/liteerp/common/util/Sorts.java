package com.liteerp.common.util;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.api.PageQuery;

import java.util.Map;

/**
 * 列表排序下推到数据库。
 *
 * <p>前端传的是实体属性名（{@code totalAmount}），SQL 里要的是列名（{@code total_amount}）。
 * 中间的映射必须由服务端白名单给出：直接拼前端字符串，等于把 {@code order by} 交给调用方，
 * 排序字段注入比 where 注入更隐蔽——它不会报错，只会让人看到一份"恰好"排错的数据。</p>
 *
 * <p>白名单外或未传排序时什么都不做，调用方随后追加默认排序，保证分页结果稳定。</p>
 */
public final class Sorts {

    private Sorts() {
    }

    /**
     * @param wrapper 查询条件
     * @param query   分页参数（读取 sortBy / sortOrder）
     * @param columns 白名单：前端字段名 → 数据库列名
     */
    public static void apply(QueryWrapper<?> wrapper, PageQuery query, Map<String, String> columns) {
        if (wrapper == null || query == null || query.getSortBy() == null) {
            return;
        }
        String column = columns.get(query.getSortBy());
        if (column == null) {
            return;
        }
        boolean asc = "asc".equalsIgnoreCase(query.getSortOrder());
        wrapper.orderBy(true, asc, column);
    }
}