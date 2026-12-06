package com.liteerp.sales.wf;

import com.liteerp.sales.service.SalesOrderService;
import com.liteerp.workflow.core.WfBizHandler;
import com.liteerp.workflow.enums.WfBizType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 销售订单接入审批。过账时才校验信用额度，审批人缺 override 权限同样会被拦下。
 */
@Component
@RequiredArgsConstructor
public class SalOrderWfHandler implements WfBizHandler {

    private final SalesOrderService orderService;

    @Override
    public String bizType() {
        return WfBizType.SAL_ORDER.name();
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