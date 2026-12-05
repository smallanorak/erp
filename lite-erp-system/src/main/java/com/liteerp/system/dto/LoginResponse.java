package com.liteerp.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "登录结果")
public class LoginResponse implements Serializable {

    private String token;
    private long expiresIn;
    private UserInfo user;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "登录用户信息")
    public static class UserInfo implements Serializable {
        private Long id;
        private String username;
        private String realName;
        private Long tenantId;
        private String tenantCode;
        private String tenantName;
        private boolean admin;
        private List<String> roles;
        private List<String> permissions;
        /** 首次登录必须改密（生产初始管理员、随机口令账号为 true） */
        private boolean mustChangePassword;
    }
}