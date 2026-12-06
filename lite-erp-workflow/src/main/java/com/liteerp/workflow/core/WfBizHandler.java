package com.liteerp.workflow.core;

/**
 * 业务单据接入审批的扩展点。
 *
 * <p>审批域不知道"采购订单"是什么，只知道某个 bizType 的单据被批完了，
 * 该由业务模块自己去过账。这样加一种新的审批单据只加一个实现类，
 * 引擎代码不用动——也就不需要在审批域里引采购、销售的依赖。</p>
 */
public interface WfBizHandler {

    /** 业务类型，与 wf_definition.biz_type 对应 */
    String bizType();

    /** 全部节点通过：单据从 PENDING 过账到 CONFIRMED */
    void onApproved(Long bizId);

    /** 被驳回：单据退回 DRAFT，允许修改后重新提交 */
    void onRejected(Long bizId, String reason);

    /**
     * 申请人主动撤回：单据同样退回 DRAFT，但语义与"被驳回"不同——
     * 业务侧记审计、给发起人发通知时不能把撤回写成驳回。
     * 默认委托给 {@link #onRejected}，需要区分的业务自行覆盖。
     */
    default void onWithdrawn(Long bizId, String reason) {
        onRejected(bizId, reason);
    }
}