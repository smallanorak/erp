package com.liteerp.workflow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 提交审批的结果。
 *
 * <p>业务方只需要看 {@link #instant}：为 true 表示这条流程没配、或金额没到阈值，
 * 单据已经直接过账；为 false 表示进了审批链，等经理处理。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApprovalResult {

    private boolean instant;
    private Long instanceId;
    private String message;

    public static ApprovalResult instant(String message) {
        return new ApprovalResult(true, null, message);
    }

    public static ApprovalResult pending(Long instanceId, String message) {
        return new ApprovalResult(false, instanceId, message);
    }
}