package com.liteerp.workflow.dto;

import com.liteerp.workflow.entity.WfNode;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 流程定义 + 节点，一次返回给配置页。
 */
@Data
public class WfDefinitionVO {

    private Long id;
    private String code;
    private String name;
    private String bizType;
    private String bizTypeLabel;
    private BigDecimal minAmount;
    private Integer enabled;
    private String remark;
    private List<WfNode> nodes;
}