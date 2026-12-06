package com.liteerp.workflow.dto;

import com.liteerp.workflow.entity.WfInstance;
import com.liteerp.workflow.entity.WfNode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 审批详情：实例 + 全部节点任务（含已处理和未处理）+ 完整节点路径。
 *
 * <p>带上 nodes 是为了让发起人看到"整条链路走到哪一步"，
 * 而不是只看到已经产生过待办的那几个节点。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WfInstanceDetail {

    private WfInstance instance;
    private List<WfTaskVO> tasks;
    private List<WfNode> nodes;
}