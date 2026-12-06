package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 意见反馈。智能客服悬浮栏「意见反馈」入口提交的内容，
 * 落本地库保存，与 FAQ Platform 是否可达无关。
 *
 * <p>type 取值：{@code bug}（问题反馈）/ {@code suggestion}（功能建议）/ {@code other}（其他）。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_feedback")
public class SysFeedback extends BaseEntity {

    private String type;

    private String content;

    private String contact;

    private Integer status;
}
