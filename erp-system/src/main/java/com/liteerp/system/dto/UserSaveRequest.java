package com.liteerp.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "用户保存请求")
public class UserSaveRequest {

    @Schema(description = "用户 ID，新增时为空")
    private Long id;

    @NotBlank(message = "账号不能为空")
    @Size(min = 3, max = 32, message = "账号长度需在 3-32 位之间")
    private String username;

    @Schema(description = "密码，新增时必填；修改时留空表示不变")
    private String password;

    @NotBlank(message = "姓名不能为空")
    private String realName;

    private String phone;

    @Email(message = "邮箱格式不正确")
    private String email;

    @Schema(description = "1 启用 / 0 停用")
    private Integer status = 1;

    @Schema(description = "角色 ID 列表")
    private List<Long> roleIds;
}