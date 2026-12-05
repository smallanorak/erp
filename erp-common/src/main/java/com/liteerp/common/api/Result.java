package com.liteerp.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 统一响应结构。
 * 约定：HTTP 状态码只表达传输层语义，业务结果一律看 code。
 */
@Data
@Schema(description = "统一响应")
public class Result<T> implements Serializable {

    @Schema(description = "业务码，0 表示成功")
    private int code;

    @Schema(description = "提示信息")
    private String msg;

    @Schema(description = "业务数据")
    private T data;

    /** 链路标识：报错时让用户把这串发过来，就能直接定位日志。 */
    @Schema(description = "链路标识")
    private String traceId;

    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> ok(T data) {
        Result<T> r = new Result<>();
        r.code = 0;
        r.msg = "ok";
        r.data = data;
        r.traceId = com.liteerp.common.context.TraceContext.get();
        return r;
    }

    public static <T> Result<T> fail(int code, String msg) {
        Result<T> r = new Result<>();
        r.code = code;
        r.msg = msg;
        r.traceId = com.liteerp.common.context.TraceContext.get();
        return r;
    }

    public boolean isSuccess() {
        return code == 0;
    }
}