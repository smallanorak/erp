package com.liteerp.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "登录请求")
public class LoginRequest {

    @NotBlank(message = "请输入账号")
    @Schema(description = "账号", example = "admin")
    private String username;

    @NotBlank(message = "请输入密码")
    @Schema(description = "密码", example = "admin123")
    private String password;

    /**
     * 账套编码。单账套部署可以留空；同一套系统服务多家公司时，
     * 同名账号（两个账套都有 admin）必须靠它区分，否则可能登进别人的账套。
     */
    @Schema(description = "账套编码，留空则按账号唯一匹配", example = "demo")
    private String tenantCode;
}