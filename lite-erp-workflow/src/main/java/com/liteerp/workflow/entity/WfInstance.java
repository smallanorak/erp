package com.liteerp.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 审批实例：一张单据一次审批。
 *
 * <p>不直接外键关联业务表：biz_type + biz_id 是软引用，
 * 这样审批域不需要反向依赖采购/销售模块，新增业务类型只要实现 WfBizHandler。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("wf_instance")
@Schema(description = "审批实例")
public class WfInstance extends BaseEntity {

    private Long defId;
    private String defName;

    private String bizType;
    private Long bizId;
    private String bizNo;
    private String title;
    private BigDecimal amount;

    private Long applicantId;
    private String applicantName;

    @Schema(description = "RUNNING / APPROVED / REJECTED / WITHDRAWN")
    private String status;

    private Integer currentSeq;
    private String currentNodeName;
    private LocalDateTime finishedAt;

    @Schema(description = "提交时的节点快照（JSON），流程改版后历史单据仍按当时的节点展示")
    private String snapshotNodes;
}