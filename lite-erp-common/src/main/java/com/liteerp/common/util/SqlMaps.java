package com.liteerp.common.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * JDBC 结果列名归一化。
 *
 * <p>同一句 {@code select ... as docNo} 在 MySQL 上列标签是 docNo，在 H2 上会被折成
 * docno，前端只能认一种写法。约定：SQL 别名一律写成 snake_case（doc_no / biz_date），
 * 出口统一经这里转成 camelCase，换数据库不用动前端。</p>
 */
public final class SqlMaps {

    private SqlMaps() {
    }

    public static Map<String, Object> row(Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        row.forEach((key, value) -> out.put(camel(key), value));
        return out;
    }

    public static List<Map<String, Object>> rows(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            out.add(row(row));
        }
        return out;
    }

    public static String camel(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        if (!lower.contains("_")) {
            return lower;
        }
        StringBuilder sb = new StringBuilder(lower.length());
        boolean upperNext = false;
        for (char c : lower.toCharArray()) {
            if (c == '_') {
                upperNext = true;
                continue;
            }
            sb.append(upperNext ? Character.toUpperCase(c) : c);
            upperNext = false;
        }
        return sb.toString();
    }
}