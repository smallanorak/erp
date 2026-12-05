package com.liteerp.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Schema(description = "用户视图")
public class UserVO implements Serializable {

    private Long id;
    private String username;
    private String realName;
    private String phone;
    private String email;
    private Integer status;
    private Integer isAdmin;
    private LocalDateTime createdAt;
    private List<Long> roleIds;
    private List<String> roleNames;
}