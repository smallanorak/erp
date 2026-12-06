package com.liteerp.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.io.Serializable;

/**
 * 分页查询基类。
 */
@Data
@Schema(description = "分页查询参数")
public class PageQuery implements Serializable {

    @Min(1)
    @Schema(description = "页码，从 1 开始", example = "1")
    private long page = 1;

    @Min(1)
    @Max(200)
    @Schema(description = "每页条数", example = "20")
    private long size = 20;

    @Schema(description = "关键字，按编码/名称模糊匹配")
    private String keyword;

    /**
     * 排序字段（实体属性名，如 totalAmount）。服务端按白名单映射成列名，
     * 白名单外的值直接忽略——不能让前端把任意字符串拼进 order by。
     */
    @Schema(description = "排序字段，取实体属性名；非白名单字段忽略", example = "totalAmount")
    private String sortBy;

    @Schema(description = "排序方向：asc / desc，缺省 desc", example = "desc")
    private String sortOrder;
}