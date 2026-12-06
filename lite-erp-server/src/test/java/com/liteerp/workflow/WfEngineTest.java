package com.liteerp.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.liteerp.common.exception.BizException;
import com.liteerp.framework.security.LoginUser;
import com.liteerp.workflow.core.WfAssigneeResolver;
import com.liteerp.workflow.core.WfBizHandler;
import com.liteerp.workflow.dto.ApprovalResult;
import com.liteerp.workflow.entity.WfDefinition;
import com.liteerp.workflow.entity.WfInstance;
import com.liteerp.workflow.entity.WfNode;
import com.liteerp.workflow.entity.WfTask;
import com.liteerp.workflow.enums.WfOperatorType;
import com.liteerp.workflow.enums.WfStatus;
import com.liteerp.workflow.enums.WfTaskStatus;
import com.liteerp.workflow.mapper.WfDefinitionMapper;
import com.liteerp.workflow.mapper.WfInstanceMapper;
import com.liteerp.workflow.mapper.WfNodeMapper;
import com.liteerp.workflow.mapper.WfTaskMapper;
import com.liteerp.workflow.service.WfEngineService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 审批引擎的关键判定，用 mock 掉的 mapper 跑，不起 Spring 上下文。
 *
 * <p>覆盖的都是"错了会静默放行或静默卡单"的地方：
 * 自己给自己批、重复点通过、审批人停用后待办没人接。</p>
 */
class WfEngineTest {

    private static final Long ME = 1001L;
    private static final Long APPLICANT = 2002L;
    private static final Long INSTANCE_ID = 3003L;
    private static final Long TASK_ID = 4004L;

    private final WfDefinitionMapper definitionMapper = mock(WfDefinitionMapper.class);
    private final WfNodeMapper nodeMapper = mock(WfNodeMapper.class);
    private final WfInstanceMapper instanceMapper = mock(WfInstanceMapper.class);
    private final WfTaskMapper taskMapper = mock(WfTaskMapper.class);
    private final WfAssigneeResolver assigneeResolver = mock(WfAssigneeResolver.class);
    private final WfBizHandler handler = mock(WfBizHandler.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<WfBizHandler> handlerProvider = mock(ObjectProvider.class);

    private WfEngineService engine;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        // 每次取流都要给新的 Stream：Stream 是一次性的，复用会报 IllegalStateException
        when(handlerProvider.orderedStream()).thenAnswer(inv -> Stream.of(handler));
        when(handler.bizType()).thenReturn("PUR_ORDER");

        engine = new WfEngineService(definitionMapper, nodeMapper, instanceMapper, taskMapper,
                handlerProvider, assigneeResolver, new ObjectMapper());

        LoginUser user = new LoginUser(ME, 1L, "demo", "buyer", "采购员", List.of("PURCHASER"), List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("每一级都只剩申请人本人时，提交直接拒绝，不允许自己给自己放行")
    void submitRejectsWhenOnlyApplicantCanApprove() {
        WfDefinition def = definition();
        WfNode node = node(1, "部门经理审批");

        when(instanceMapper.selectCount(any())).thenReturn(0L);
        when(definitionMapper.selectOne(any())).thenReturn(def);
        when(nodeMapper.selectList(any())).thenReturn(List.of(node));
        // 无论节点配置解析还是回落管理员，拿到的都只有申请人自己
        when(assigneeResolver.resolve(anyString(), anyString(), eq(ME)))
                .thenReturn(List.of(new WfAssigneeResolver.WfAssignee(ME, "申请人")));

        assertThatThrownBy(() -> engine.submit("PUR_ORDER", 9001L, "CG001", "采购单", BigDecimal.TEN))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(7006);

        // 拒绝了就不该留下实例：否则单据停在"审批中"但没人能批
        verify(instanceMapper, never()).insert(any(WfInstance.class));
    }

    @Test
    @DisplayName("账套只有一名管理员时，他自己提交的单据直接确认，不把单据卡在没人能批的审批里")
    void submitConfirmsInstantlyForSoleAdmin() {
        WfDefinition def = definition();
        WfNode node = node(1, "部门经理审批");

        when(instanceMapper.selectCount(any())).thenReturn(0L);
        when(definitionMapper.selectOne(any())).thenReturn(def);
        when(nodeMapper.selectList(any())).thenReturn(List.of(node));
        // 部门没挂负责人、管理员又只有他一个：节点解析和回落管理员都只剩申请人
        when(assigneeResolver.resolve(anyString(), anyString(), eq(ME)))
                .thenReturn(List.of(new WfAssigneeResolver.WfAssignee(ME, "管理员")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new LoginUser(ME, 1L, "demo", "admin", "管理员", List.of("ADMIN"), List.of()),
                        null, List.of()));

        ApprovalResult result = engine.submit("PUR_ORDER", 9001L, "CG001", "采购单", BigDecimal.TEN);

        assertThat(result.isInstant()).isTrue();
        assertThat(result.getMessage()).contains("直接确认");
        verify(instanceMapper, never()).insert(any(WfInstance.class));
    }

    @Test
    @DisplayName("重复点通过：第二次状态条件更新影响 0 行，判为已处理")
    void approveTwiceFailsOnSecondAttempt() {
        WfTask task = pendingTask();
        WfInstance instance = runningInstance();
        WfNode node = node(1, "部门经理审批");

        when(taskMapper.selectById(TASK_ID)).thenReturn(task);
        when(instanceMapper.selectById(INSTANCE_ID)).thenReturn(instance);
        when(nodeMapper.selectById(task.getNodeId())).thenReturn(node);
        when(taskMapper.handlePending(eq(TASK_ID), anyString(), any(), any(), any(), anyString(), any()))
                .thenReturn(0);

        assertThatThrownBy(() -> engine.approve(TASK_ID, "同意"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(7002);
    }

    @Test
    @DisplayName("审批人停用：同节点还有别人待处理时，直接作废这一条，流程继续")
    void handoverCancelsTaskWhenPeerStillPending() {
        WfTask task = pendingTask();
        WfInstance instance = runningInstance();
        when(taskMapper.selectList(any())).thenReturn(List.of(task));
        when(instanceMapper.selectById(INSTANCE_ID)).thenReturn(instance);
        when(nodeMapper.selectById(task.getNodeId())).thenReturn(node(1, "部门经理审批"));
        when(taskMapper.selectCount(any())).thenReturn(1L);
        when(taskMapper.update(any(), any())).thenReturn(1);

        assertThat(engine.handoverPendingOf(ME, "审批人账号已停用")).isEqualTo(1);
        // 并签节点还有别人，实例不该被退回
        assertThat(instance.getStatus()).isEqualTo(WfStatus.RUNNING.name());
        verify(handler, never()).onRejected(any(), anyString());
    }

    @Test
    @DisplayName("审批人停用且无人可接：整单退回发起人，把单据放回可编辑状态")
    void handoverReturnsToApplicantWhenNobodyLeft() {
        WfTask task = pendingTask();
        WfInstance instance = runningInstance();
        when(taskMapper.selectList(any())).thenReturn(List.of(task));
        when(instanceMapper.selectById(INSTANCE_ID)).thenReturn(instance);
        when(nodeMapper.selectById(task.getNodeId())).thenReturn(node(1, "部门经理审批"));
        when(taskMapper.selectCount(any())).thenReturn(0L);
        when(taskMapper.update(any(), any())).thenReturn(1);
        when(instanceMapper.updateById(any(WfInstance.class))).thenReturn(1);
        // 离职的正是唯一审批人：节点解析和回落管理员都只剩他
        when(assigneeResolver.resolve(anyString(), anyString(), eq(APPLICANT)))
                .thenReturn(List.of(new WfAssigneeResolver.WfAssignee(ME, "已停用的人")));

        assertThat(engine.handoverPendingOf(ME, "审批人账号已停用")).isEqualTo(1);
        assertThat(instance.getStatus()).isEqualTo(WfStatus.REJECTED.name());
        verify(handler).onRejected(eq(instance.getBizId()), anyString());
    }

    // ---------------- 测试数据 ----------------

    private WfDefinition definition() {
        WfDefinition def = new WfDefinition();
        def.setId(5005L);
        def.setName("采购订单审批");
        def.setBizType("PUR_ORDER");
        def.setEnabled(1);
        def.setMinAmount(BigDecimal.ZERO);
        return def;
    }

    private WfNode node(int seq, String name) {
        WfNode node = new WfNode();
        node.setId(6006L);
        node.setDefId(5005L);
        node.setSeqNo(seq);
        node.setName(name);
        node.setOperatorType(WfOperatorType.ROLE.name());
        node.setOperatorValue("ADMIN");
        // 默认并签：一个人通过就算过，才符合"同层有人待处理就直接作废"的前提
        node.setApproveMode("ANY");
        return node;
    }

    private WfTask pendingTask() {
        WfTask task = new WfTask();
        task.setId(TASK_ID);
        task.setInstanceId(INSTANCE_ID);
        task.setNodeId(6006L);
        task.setSeqNo(1);
        task.setNodeName("部门经理审批");
        task.setAssigneeId(ME);
        task.setAssigneeName("采购员");
        task.setStatus(WfTaskStatus.PENDING.name());
        return task;
    }

    private WfInstance runningInstance() {
        WfInstance instance = new WfInstance();
        instance.setId(INSTANCE_ID);
        instance.setDefId(5005L);
        instance.setBizType("PUR_ORDER");
        instance.setBizId(9001L);
        instance.setBizNo("CG001");
        instance.setTitle("采购单");
        instance.setApplicantId(APPLICANT);
        instance.setApplicantName("申请人");
        instance.setStatus(WfStatus.RUNNING.name());
        return instance;
    }
}