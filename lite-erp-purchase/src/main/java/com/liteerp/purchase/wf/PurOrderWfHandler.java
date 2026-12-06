package com.liteerp.purchase.wf;

import com.liteerp.purchase.service.PurchaseOrderService;
import com.liteerp.workflow.core.WfBizHandler;
import com.liteerp.workflow.enums.WfBizType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 采购订单接入审批：审批通过才过账，驳回退回草稿。
 *
 * <p>放在采购模块而不是审批模块，是为了让依赖方向单一：
 * 采购依赖审批（提交），审批回调采购（过账）——通过接口解耦，审批模块不认识采购。</p>
 */
@Component
@RequiredArgsConstructor
public class PurOrderWfHandler implements WfBizHandler {

    private final PurchaseOrderService orderService;

    @Override
    public String bizType() {
        return WfBizType.PUR_ORDER.name();
    }

    @Override
    public void onApproved(Long bizId) {
        orderService.approvePassed(bizId);
    }

    @Override
    public void onRejected(Long bizId, String reason) {
        orderService.approveRejected(bizId);
    }
}