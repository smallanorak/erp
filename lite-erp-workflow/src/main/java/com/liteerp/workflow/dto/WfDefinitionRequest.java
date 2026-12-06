package com.liteerp.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 流程配置的保存请求：一次提交整条流程（头部 + 全部节点）。
 *
 * <p>节点按数组顺序重排 seq_no，前端拖动排序即可，不需要维护序号。</p>
 */
@Data
public class WfDefinitionRequest {

    private Long id;

    @NotBlank(message = "流程编码不能为空")
    private String code;

    @NotBlank(message = "流程名称不能为空")
    private String name;

    @NotBlank(message = "业务类型不能为空")
    private String bizType;

    /** 0 表示不做金额限制，所有单据都审批 */
    private BigDecimal minAmount;

    private Integer enabled;

    private String remark;

    @Valid
    @NotEmpty(message = "至少配置一个审批节点")
    private List<Node> nodes;

    @Data
    public static class Node {

        @NotBlank(message = "节点名称不能为空")
        private String name;

        /** ROLE / USER / DEPT_MANAGER */
        @NotBlank(message = "请选择节点操作人类型")
        private String operatorType;

        /** ROLE 存角色码，USER 存用户 id，DEPT_MANAGER 留空 */
        private String operatorValue;

        private String operatorLabel;

        /** ANY 或 ALL，默认 ANY */
        private String approveMode;
    }
}