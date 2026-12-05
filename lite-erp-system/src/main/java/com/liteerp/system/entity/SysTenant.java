package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_tenant")
public class SysTenant extends BaseEntity {

    private String code;
    private String name;
    /** 1 启用 / 0 停用 */
    private Integer status;
    private LocalDateTime expireAt;
    private String contactName;
    private String contactPhone;
    /** 套餐：FREE / STANDARD / ENTERPRISE，仅用于展示与配额扩展 */
    private String plan;
}