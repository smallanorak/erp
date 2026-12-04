package com.liteerp.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 批量导入结果。
 *
 * <p>语义是"全有或全无"：只要有任何一行校验失败，整批都不写入，{@code committed=false}，
 * 用户改完再传一次即可。部分成功会造成"到底导进去多少"的扯皮，不如不给。</p>
 */
@Data
@Schema(description = "导入结果")
public class ImportResult implements Serializable {

    @Schema(description = "数据行总数")
    private int total;

    @Schema(description = "成功写入行数")
    private int success;

    @Schema(description = "校验失败行数")
    private int failed;

    @Schema(description = "是否已写入数据库")
    private boolean committed;

    @Schema(description = "错误明细，最多返回 200 条")
    private List<RowError> errors = new ArrayList<>();

    public static ImportResult rejected(int total, List<RowError> errors) {
        ImportResult r = new ImportResult();
        r.total = total;
        r.success = 0;
        r.failed = errors.size();
        r.committed = false;
        r.errors = errors.size() > 200 ? errors.subList(0, 200) : errors;
        return r;
    }

    public static ImportResult committed(int total, int success) {
        ImportResult r = new ImportResult();
        r.total = total;
        r.success = success;
        r.failed = 0;
        r.committed = true;
        return r;
    }

    @Data
    @Schema(description = "行级错误")
    public static class RowError implements Serializable {
        @Schema(description = "Excel 行号，从 2 开始（1 是表头）")
        private int rowNo;
        @Schema(description = "错误原因")
        private String message;

        public RowError() {
        }

        public RowError(int rowNo, String message) {
            this.rowNo = rowNo;
            this.message = message;
        }
    }
}