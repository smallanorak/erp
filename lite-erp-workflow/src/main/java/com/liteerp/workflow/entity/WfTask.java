package com.liteerp.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 审批任务：一个节点解析出的每个审批人各一条待办。
 *
 * <p>ANY 模式下任何一条通过，同节点其余 PENDING 置 CANCELLED；
 * ALL 模式下全部通过才算节点完成。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_task")
@Schema(description = "审批任务")
public class WfTask extends BaseEntity {

    private Long instanceId;
    private Long nodeId;
    private Integer seqNo;
    private String nodeName;

    private Long assigneeId;
    private String assigneeName;

    @Schema(description = "PENDING / APPROVED / REJECTED / CANCELLED")
    private String status;

    private String comment;
    private LocalDateTime handledAt;
    private Long handledBy;
    private String handledByName;

    /** 驳回方式：PREV 退回上一节点 / INITIATOR 打回整单 */
    private String rejectMode;

    /** 已提醒次数：待办超时后由定时任务累加，界面据此显示"已提醒 N 次" */
    private Integer remindCount;

    /** 上次提醒时间，用来做提醒间隔限流 */
    private LocalDateTime lastRemindAt;
}