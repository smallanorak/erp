package com.liteerp.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 意见反馈提交请求。
 */
@Data
@Schema(description = "意见反馈提交请求")
public class FeedbackSaveRequest {

    @NotBlank(message = "反馈类型不能为空")
    @Pattern(regexp = "bug|suggestion|other", message = "反馈类型不合法")
    @Schema(description = "反馈类型：bug / suggestion / other", example = "bug")
    private String type;

    @NotBlank(message = "反馈内容不能为空")
    @Size(max = 2000, message = "反馈内容不能超过 2000 字")
    @Schema(description = "反馈内容", example = "采购入库页在保存时报错")
    private String content;

    @Size(max = 200, message = "联系方式不能超过 200 字")
    @Schema(description = "联系方式（选填）", example = "邮箱或微信号")
    private String contact;
}
