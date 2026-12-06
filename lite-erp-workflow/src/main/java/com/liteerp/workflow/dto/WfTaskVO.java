package com.liteerp.workflow.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 待办/已办列表项：任务字段 + 单据快照。
 *
 * <p>审批中心是"跨单据"的列表，如果只返回 task 再让前端逐条查单据，
 * 一页 20 条就是 20 次请求。这里一次性把需要的单据字段带出来。</p>
 */
@Data
public class WfTaskVO {

    private Long id;
    private Long instanceId;
    private Integer seqNo;
    private String nodeName;
    private String status;
    private String comment;
    private LocalDateTime handledAt;
    private String handledByName;
    /** 待办阶段的操作人：发起人在流转详情里能看到"下一关是谁" */
    private String assigneeName;
    private String rejectMode;
    private LocalDateTime createdAt;

    /** 待办已等待小时数：只在超时阈值之上才给值，前端据此标红"已超时 N 小时" */
    private Long overdueHours;
    /** 已提醒次数 */
    private Integer remindCount;
    private LocalDateTime lastRemindAt;

    private Long bizId;
    private String bizType;
    private String bizTypeLabel;
    private String bizNo;
    private String title;
    private BigDecimal amount;
    private String applicantName;
    private String instanceStatus;
    private String currentNodeName;
}