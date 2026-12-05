package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统参数（键值型）。公司抬头、单据打印配置、默认仓库等"实施时才定"的东西放这里，
 * 避免为了改一行公司名而重新发版。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_setting")
public class SysSetting extends BaseEntity {

    private String settingKey;

    private String settingValue;

    private String remark;
}