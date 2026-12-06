package com.liteerp.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.audit.AuditTargetContext;
import com.liteerp.framework.security.LoginUser;
import com.liteerp.framework.security.SecurityUtils;
import com.liteerp.workflow.core.WfAssigneeResolver;
import com.liteerp.workflow.core.WfBizHandler;
import com.liteerp.workflow.dto.ApprovalResult;
import com.liteerp.workflow.dto.WfInstanceDetail;
import com.liteerp.workflow.dto.WfTaskVO;
import com.liteerp.workflow.entity.WfDefinition;
import com.liteerp.workflow.entity.WfInstance;
import com.liteerp.workflow.entity.WfNode;
import com.liteerp.workflow.entity.WfTask;
import com.liteerp.workflow.enums.WfBizType;
import com.liteerp.workflow.enums.WfOperatorType;
import com.liteerp.workflow.enums.WfStatus;
import com.liteerp.workflow.enums.WfTaskStatus;
import com.liteerp.workflow.mapper.WfDefinitionMapper;
import com.liteerp.workflow.mapper.WfInstanceMapper;
import com.liteerp.workflow.mapper.WfNodeMapper;
import com.liteerp.workflow.mapper.WfTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 审批引擎。
 *
 * <p>一次审批的生命周期：submit 建实例 → 逐节点生成待办 → approve 推到下一节点
 * → 最后一个节点通过后回调业务 Hander 过账。驳回有两种走法：
 * 默认退回上一节点重审（实例继续 RUNNING），或打回整单退回发起人（实例 REJECTED）。</p>
 *
 * <p>几处刻意的取舍：</p>
 * <ul>
 *   <li>申请人不能审批自己的单据；解析不到其他审批人时回落到管理员角色，
 *       而不是"跳过审批"——自己给自己放行是最常见的越权来源。</li>
 *   <li>节点解析出 0 个审批人（比如部门没挂负责人、角色下没人）同样回落管理员。</li>
 *   <li>回落管理员后仍然空（账套只有一名管理员，且他就是申请人）时，
 *       若申请人是管理员则直接确认并返回提示，而不是报错——新装系统只有一个人，
 *       报错会把第一张单据永久卡死。非管理员仍按 {@code WF_NO_APPROVER} 拦住。</li>
 *   <li>审批权限只看"这条待办是不是指派给你的"，不看权限码：
 *       节点配了具体某个人，那个人就该能批，哪怕他只是普通员工。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WfEngineService {

    private static final String FALLBACK_ROLE = "ADMIN";
    private static final String REJECT_PREV = "PREV";
    private static final String REJECT_INITIATOR = "INITIATOR";

    private final WfDefinitionMapper definitionMapper;
    private final WfNodeMapper nodeMapper;
    private final WfInstanceMapper instanceMapper;
    private final WfTaskMapper taskMapper;
    /**
     * 业务 Handler 用 ObjectProvider 延迟取：Handler 反过来依赖业务 Service，
     * 而业务 Service 又依赖本引擎（提交审批），构造期注入会形成循环依赖。
     */
    private final ObjectProvider<WfBizHandler> handlerProvider;
    private final WfAssigneeResolver assigneeResolver;
    private final ObjectMapper objectMapper;

    /** 待办超过多少小时算超时；<=0 表示不在列表里标红 */
    @Value("${liteerp.workflow.overdue-hours:24}")
    private long overdueHours = 24;

    // ---------------- 提交 ----------------

    /**
     * 提交审批。返回 instant=true 表示无需审批、业务方应立即过账。
     */
    @Transactional(rollbackFor = Exception.class)
    public ApprovalResult submit(String bizType, Long bizId, String bizNo, String title, BigDecimal amount) {
        WfBizHandler handler = handlerOf(bizType);

        Long running = instanceMapper.selectCount(new QueryWrapper<WfInstance>()
                .eq("biz_type", bizType).eq("biz_id", bizId)
                .eq("status", WfStatus.RUNNING.name()));
        if (running != null && running > 0) {
            throw BizException.of(ErrorCode.WF_INSTANCE_RUNNING);
        }

        WfDefinition def = definitionMapper.selectOne(new QueryWrapper<WfDefinition>()
                .eq("biz_type", bizType).eq("enabled", 1).last("limit 1"));
        if (def == null) {
            return ApprovalResult.instant("未配置审批流程，已直接确认");
        }
        BigDecimal threshold = def.getMinAmount() == null ? BigDecimal.ZERO : def.getMinAmount();
        if (threshold.signum() > 0 && (amount == null || amount.compareTo(threshold) < 0)) {
            return ApprovalResult.instant("单据金额未达到审批阈值，已直接确认");
        }

        List<WfNode> nodes = nodesOf(def.getId());
        if (nodes.isEmpty()) {
            return ApprovalResult.instant("流程没有配置节点，已直接确认");
        }

        LoginUser user = SecurityUtils.currentUser();
        // 预检：整条流程一个"非申请人"的审批人都解析不出来时，提交只会一路跳过，
        // 等于自己给自己放行。这种情况直接拒绝并让人去补审批人，不能静默通过。
        // 例外：账套里只有一名管理员（新装系统、个人账套），没有第二个人能批；
        // 此时报错等于把单据永久卡死，按"直接确认"处理，并在返回文案里点明该去配审批人。
        boolean anyRealApprover = nodes.stream()
                .anyMatch(n -> !effectiveAssignees(n, user.getUserId()).isEmpty());
        if (!anyRealApprover) {
            if (isAdmin(user)) {
                log.warn("流程「{}」无可指派审批人（{} 是唯一管理员），按直接确认处理",
                        def.getName(), user.getUsername());
                return ApprovalResult.instant("流程没有可指派的审批人（当前只有一名管理员），已直接确认");
            }
            throw BizException.of(ErrorCode.WF_NO_APPROVER,
                    "流程「" + def.getName() + "」每一级都解析不到审批人（本人不能审批自己的单据），"
                            + "请先在流程配置里补齐审批人或指定部门负责人");
        }

        WfInstance instance = new WfInstance();
        instance.setDefId(def.getId());
        instance.setDefName(def.getName());
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setBizNo(bizNo);
        instance.setTitle(title);
        instance.setAmount(amount);
        instance.setApplicantId(user.getUserId());
        instance.setApplicantName(displayName(user));
        instance.setStatus(WfStatus.RUNNING.name());
        // 节点快照：流程后续被改版（节点整体替换）也不会污染这张在途/历史单据的轨迹
        instance.setSnapshotNodes(writeSnapshot(nodes));
        instanceMapper.insert(instance);

        // handler 在 approve 时再取一次：单据状态已过账，重复过账会被业务侧拦下
        startNode(instance, nodes, nodes.get(0), handler);
        return ApprovalResult.pending(instance.getId(), "已提交审批，等待 " + nodes.get(0).getName());
    }

    // ---------------- 审批动作 ----------------

    @Transactional(rollbackFor = Exception.class)
    public void approve(Long taskId, String comment) {
        WfTask task = requireMyPendingTask(taskId);
        WfInstance instance = requireRunning(task.getInstanceId());
        markAuditTarget(instance);
        WfNode node = nodeMapper.selectById(task.getNodeId());
        LoginUser user = SecurityUtils.currentUser();

        // 状态条件更新：同一待办被两个人同时点"通过"时，只有一个能落地
        markHandled(task, WfTaskStatus.APPROVED, comment, user, null);

        boolean allMode = "ALL".equals(node == null ? null : node.getApproveMode());
        if (allMode) {
            Long waiting = taskMapper.selectCount(new QueryWrapper<WfTask>()
                    .eq("instance_id", instance.getId())
                    .eq("seq_no", task.getSeqNo())
                    .eq("status", WfTaskStatus.PENDING.name()));
            if (waiting != null && waiting > 0) {
                // 会签节点：还有人没处理，实例停在当前节点
                return;
            }
        } else {
            cancelSiblings(instance.getId(), task.getSeqNo());
        }

        List<WfNode> nodes = nodesOf(instance.getDefId());
        WfNode next = nodes.stream()
                .filter(n -> n.getSeqNo() != null && task.getSeqNo() != null
                        && n.getSeqNo() > task.getSeqNo())
                .findFirst().orElse(null);
        if (next == null) {
            finishApproved(instance, handlerOf(instance.getBizType()));
            return;
        }
        startNode(instance, nodes, next, handlerOf(instance.getBizType()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void reject(Long taskId, String comment, String mode) {
        WfTask task = requireMyPendingTask(taskId);
        WfInstance instance = requireRunning(task.getInstanceId());
        markAuditTarget(instance);
        LoginUser user = SecurityUtils.currentUser();
        String rejectMode = "INITIATOR".equalsIgnoreCase(mode) ? REJECT_INITIATOR : REJECT_PREV;

        markHandled(task, WfTaskStatus.REJECTED, comment, user, rejectMode);

        cancelAllPending(instance.getId());

        // 退回上一节点：实例仍然在走，只是退回重审；没有上一节点（首节点驳回）
        // 或上一节点解析不出审批人时，等同于打回整单——不能把单据留在一个没人能批的位置。
        if (REJECT_PREV.equals(rejectMode)) {
            List<WfNode> nodes = nodesOf(instance.getDefId());
            WfNode prev = previousNode(nodes, task.getSeqNo());
            if (prev != null && hasAssignees(prev, instance)) {
                instance.setCurrentSeq(prev.getSeqNo());
                instance.setCurrentNodeName(prev.getName());
                instanceMapper.updateById(instance);
                startNode(instance, nodes, prev, handlerOf(instance.getBizType()));
                log.info("审批退回到上一节点：{} {}，{} → {}", instance.getBizType(), instance.getBizNo(),
                        task.getNodeName(), prev.getName());
                return;
            }
        }

        instance.setStatus(WfStatus.REJECTED.name());
        instance.setFinishedAt(LocalDateTime.now());
        instance.setCurrentNodeName("已驳回");
        instanceMapper.updateById(instance);

        handlerOf(instance.getBizType())
                .onRejected(instance.getBizId(), StringUtils.hasText(comment) ? comment : "审批驳回");
        log.info("审批驳回：{} {}，理由：{}", instance.getBizType(), instance.getBizNo(), comment);
    }

    /** 申请人撤回自己提交的单据，单据回到草稿可改。 */
    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long instanceId) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "审批实例不存在");
        }
        if (!WfStatus.RUNNING.name().equals(instance.getStatus())) {
            throw BizException.of(ErrorCode.WF_STATUS_INVALID, "只有审批中的单据可撤回");
        }
        Long me = SecurityUtils.currentUserId();
        if (!me.equals(instance.getApplicantId())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "只能撤回自己提交的单据");
        }
        markAuditTarget(instance);
        cancelAllPending(instanceId);
        instance.setStatus(WfStatus.WITHDRAWN.name());
        instance.setFinishedAt(LocalDateTime.now());
        instance.setCurrentNodeName("已撤回");
        instanceMapper.updateById(instance);
        handlerOf(instance.getBizType()).onWithdrawn(instance.getBizId(), "申请人撤回");
    }

    // ---------------- 账号离岗移交 ----------------

    /**
     * 账号停用或删除时，把它名下的待办交出去。
     *
     * <p>不处理的话，审批停在某人身上、这个人又停用了，单据就永久卡在"审批中"：
     * 申请人不改、管理员也不能代批，最后只剩撤单重提一条路。
     * 处理顺序：同节点还有别人待处理 → 直接作废这一条（并签本来一个人通过就够）；
     * 否则转给同节点解析出的其他审批人；再没人接就退回发起人，让单据回到可编辑状态。</p>
     *
     * @return 实际处理的待办条数
     */
    @Transactional(rollbackFor = Exception.class)
    public int handoverPendingOf(Long userId, String reason) {
        if (userId == null) {
            return 0;
        }
        List<WfTask> pending = taskMapper.selectList(new QueryWrapper<WfTask>()
                .eq("assignee_id", userId)
                .eq("status", WfTaskStatus.PENDING.name()));
        int handled = 0;
        for (WfTask task : pending) {
            WfInstance instance = instanceMapper.selectById(task.getInstanceId());
            if (instance == null || !WfStatus.RUNNING.name().equals(instance.getStatus())) {
                // 实例已经结束，残留待办不会进任何人的列表，直接作废
                cancelPending(task.getId());
                handled++;
                continue;
            }
            try {
                handoverOne(instance, task, reason);
                handled++;
            } catch (Exception e) {
                // 单条转不出去不能拦住整批：剩下的待办继续处理
                log.warn("待办 {} 移交失败（账号 {}）：{}", task.getId(), userId, e.getMessage());
            }
        }
        if (handled > 0) {
            log.info("账号 {} 的 {} 条待办已移交，原因：{}", userId, handled, reason);
        }
        return handled;
    }

    private void handoverOne(WfInstance instance, WfTask task, String reason) {
        WfNode node = task.getNodeId() == null ? null : nodeMapper.selectById(task.getNodeId());
        boolean allMode = node != null && "ALL".equals(node.getApproveMode());
        if (!allMode) {
            // 并签节点：同层还有人待处理，作废这条后流程自己会往下走
            Long others = taskMapper.selectCount(new QueryWrapper<WfTask>()
                    .eq("instance_id", instance.getId())
                    .eq("seq_no", task.getSeqNo())
                    .eq("status", WfTaskStatus.PENDING.name())
                    .ne("id", task.getId()));
            if (others != null && others > 0) {
                cancelPending(task.getId());
                return;
            }
        }

        WfAssigneeResolver.WfAssignee successor = node == null ? null
                : effectiveAssignees(node, instance.getApplicantId()).stream()
                .filter(a -> !a.userId().equals(task.getAssigneeId()))
                .findFirst().orElse(null);
        if (successor != null && reassignPending(task, successor, reason)) {
            log.info("待办 {} 由 {} 转给 {}（{}）", task.getId(), task.getAssigneeName(),
                    successor.name(), reason);
            return;
        }

        // 没人能接：整单退回发起人。留在原地只会让单据永远停在"审批中"
        cancelAllPending(instance.getId());
        instance.setStatus(WfStatus.REJECTED.name());
        instance.setFinishedAt(LocalDateTime.now());
        instance.setCurrentNodeName("审批人已离岗，退回发起人");
        instanceMapper.updateById(instance);
        handlerOf(instance.getBizType()).onRejected(instance.getBizId(),
                reason + "，单据已退回，请重新提交");
        log.info("待办 {} 无人可接，单据 {} 退回发起人", task.getId(), instance.getBizNo());
    }

    /** 作废待办，同样带 status='PENDING' 条件，避免把刚被处理掉的任务改坏 */
    private boolean cancelPending(Long taskId) {
        WfTask patch = new WfTask();
        patch.setStatus(WfTaskStatus.CANCELLED.name());
        return taskMapper.update(patch, new QueryWrapper<WfTask>()
                .eq("id", taskId).eq("status", WfTaskStatus.PENDING.name())) > 0;
    }

    private boolean reassignPending(WfTask task, WfAssigneeResolver.WfAssignee successor, String reason) {
        WfTask patch = new WfTask();
        patch.setAssigneeId(successor.userId());
        patch.setAssigneeName(successor.name());
        patch.setComment(StringUtils.hasText(task.getComment())
                ? task.getComment() + "；" + reason : reason);
        return taskMapper.update(patch, new QueryWrapper<WfTask>()
                .eq("id", task.getId()).eq("status", WfTaskStatus.PENDING.name())) > 0;
    }

    // ---------------- 查询 ----------------

    public PageResult<WfTaskVO> myPending(PageQuery query) {
        QueryWrapper<WfTask> wrapper = new QueryWrapper<WfTask>()
                .eq("assignee_id", SecurityUtils.currentUserId())
                .eq("status", WfTaskStatus.PENDING.name())
                .orderByDesc("created_at");
        return toVOPage(taskMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    /** 我处理过的（通过 / 驳回），用于"已办"页签 */
    public PageResult<WfTaskVO> myHandled(PageQuery query) {
        QueryWrapper<WfTask> wrapper = new QueryWrapper<WfTask>()
                .eq("handled_by", SecurityUtils.currentUserId())
                .ne("status", WfTaskStatus.PENDING.name())
                .orderByDesc("handled_at");
        return toVOPage(taskMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public PageResult<WfInstance> myInstances(PageQuery query, String status) {
        QueryWrapper<WfInstance> wrapper = new QueryWrapper<WfInstance>()
                .eq("applicant_id", SecurityUtils.currentUserId());
        if (StringUtils.hasText(status)) {
            wrapper.eq("status", status);
        }
        wrapper.orderByDesc("created_at");
        return PageResult.of(instanceMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    /** 单据详情页展示审批进度：取最近一次实例（可能为空） */
    public WfInstance instanceOf(String bizType, Long bizId) {
        return instanceMapper.selectOne(new QueryWrapper<WfInstance>()
                .eq("biz_type", bizType).eq("biz_id", bizId)
                .orderByDesc("created_at").last("limit 1"));
    }

    public List<WfTask> tasksOf(Long instanceId) {
        return taskMapper.selectList(new QueryWrapper<WfTask>()
                .eq("instance_id", instanceId).orderByAsc("seq_no", "id"));
    }

    public List<WfTask> pendingTasksOf(Long instanceId) {
        return taskMapper.selectList(new QueryWrapper<WfTask>()
                .eq("instance_id", instanceId)
                .eq("status", WfTaskStatus.PENDING.name())
                .orderByAsc("seq_no"));
    }

    /** 审批详情：实例 + 全部任务（含已处理）+ 完整节点路径，发起人据此看流转状态与操作人 */
    public WfInstanceDetail detail(Long instanceId) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "审批实例不存在");
        }
        List<WfTask> tasks = tasksOf(instanceId);
        requireVisible(instance, tasks);
        // 用实例快照而不是当前定义：流程改版后历史单据的节点名与层级不能被改写
        return new WfInstanceDetail(instance,
                tasks.stream().map(t -> toVO(t, instance)).toList(),
                readSnapshot(instance));
    }

    /**
     * 按单据查审批进度，同样要走可见性校验——
     * 否则任何登录账号只要猜到 bizId 就能读到别人单据的金额与审批状态。
     */
    public WfInstance instanceOfVisible(String bizType, Long bizId) {
        WfInstance instance = instanceOf(bizType, bizId);
        if (instance == null) {
            return null;
        }
        // 不可见时返回 null 而不是抛错：既不泄露"这条单据有没有在审批"，
        // 也不会让没权限看审批的人打开单据详情时报错
        return canView(instance, tasksOf(instance.getId())) ? instance : null;
    }

    /** 待我审批的条数，给侧边栏红点用 */
    public long pendingCount() {
        Long count = taskMapper.selectCount(new QueryWrapper<WfTask>()
                .eq("assignee_id", SecurityUtils.currentUserId())
                .eq("status", WfTaskStatus.PENDING.name()));
        return count == null ? 0 : count;
    }

    // ---------------- 内部 ----------------

    /**
     * 审批动作的审计要能直接看出"动的是哪张单"。
     * 审批接口的入参只有 taskId，光看 target 只能反查 uri，这里把单号带上。
     */
    private void markAuditTarget(WfInstance instance) {
        AuditTargetContext.set(instance.getBizNo() + "（" + WfBizType.labelOf(instance.getBizType()) + "）");
    }

    private void startNode(WfInstance instance, List<WfNode> nodes, WfNode node, WfBizHandler handler) {
        List<WfAssigneeResolver.WfAssignee> effective = effectiveAssignees(node, instance.getApplicantId());

        if (effective.isEmpty()) {
            // 连管理员都只剩申请人自己：跳过节点，避免单据卡死在无人可批的节点上。
            // 但必须留痕——否则"配置错误导致无审批直接过账"在界面上看不出来。
            log.warn("节点 {} 无可用审批人，自动跳过（单据 {}）", node.getName(), instance.getBizNo());
            recordSkipped(instance, node);
            WfNode next = nodes.stream()
                    .filter(n -> n.getSeqNo() != null && n.getSeqNo() > node.getSeqNo())
                    .findFirst().orElse(null);
            if (next == null) {
                finishApproved(instance, handler);
            } else {
                startNode(instance, nodes, next, handler);
            }
            return;
        }

        for (WfAssigneeResolver.WfAssignee assignee : effective) {
            WfTask task = new WfTask();
            task.setInstanceId(instance.getId());
            task.setNodeId(node.getId());
            task.setSeqNo(node.getSeqNo());
            task.setNodeName(node.getName());
            task.setAssigneeId(assignee.userId());
            task.setAssigneeName(assignee.name());
            task.setStatus(WfTaskStatus.PENDING.name());
            taskMapper.insert(task);
        }

        instance.setCurrentSeq(node.getSeqNo());
        instance.setCurrentNodeName(node.getName());
        instanceMapper.updateById(instance);
    }

    /** 申请人是否管理员：决定"没有审批人"时是直接确认还是拦住 */
    private boolean isAdmin(LoginUser user) {
        return user != null && user.getRoles() != null && user.getRoles().contains(FALLBACK_ROLE);
    }

    /**
     * 节点实际可审批的人：先按配置解析，去掉申请人本人（不能自批）；
     * 空了才回落管理员角色，同样去掉申请人。返回空表示这一级没人能批。
     */
    private List<WfAssigneeResolver.WfAssignee> effectiveAssignees(WfNode node, Long applicantId) {
        List<WfAssigneeResolver.WfAssignee> assignees =
                assigneeResolver.resolve(node.getOperatorType(), node.getOperatorValue(), applicantId);
        List<WfAssigneeResolver.WfAssignee> effective = new ArrayList<>(assignees);
        effective.removeIf(a -> a.userId().equals(applicantId));
        if (!effective.isEmpty()) {
            return effective;
        }
        List<WfAssigneeResolver.WfAssignee> admins =
                assigneeResolver.resolve(WfOperatorType.ROLE.name(), FALLBACK_ROLE, applicantId);
        effective = new ArrayList<>(admins);
        effective.removeIf(a -> a.userId().equals(applicantId));
        if (!effective.isEmpty()) {
            log.info("节点 {} 解析不到审批人（{}），回落管理员 {} 人",
                    node.getName(), node.getOperatorLabel(), effective.size());
        }
        return effective;
    }

    /** 跳过节点留痕：任务表记一条 SKIPPED，发起人在流转详情里能看到"这一层没人批，被跳过了" */
    private void recordSkipped(WfInstance instance, WfNode node) {
        WfTask skipped = new WfTask();
        skipped.setInstanceId(instance.getId());
        skipped.setNodeId(node.getId());
        skipped.setSeqNo(node.getSeqNo());
        skipped.setNodeName(node.getName());
        // assignee_id 非空约束，这里用申请人占位；状态不是 PENDING，不会进任何人的待办
        skipped.setAssigneeId(instance.getApplicantId());
        skipped.setAssigneeName("系统");
        skipped.setStatus(WfTaskStatus.SKIPPED.name());
        skipped.setComment("该节点解析不到可用审批人，已自动跳过");
        taskMapper.insert(skipped);
    }

    private String writeSnapshot(List<WfNode> nodes) {
        try {
            return objectMapper.writeValueAsString(nodes);
        } catch (JsonProcessingException e) {
            // 快照写失败不能挡住提交，退化成"按当前定义展示"
            log.warn("流程节点快照序列化失败，实例将按当前定义展示轨迹", e);
            return null;
        }
    }

    private List<WfNode> readSnapshot(WfInstance instance) {
        if (!StringUtils.hasText(instance.getSnapshotNodes())) {
            return nodesOf(instance.getDefId());
        }
        try {
            return objectMapper.readValue(instance.getSnapshotNodes(), new TypeReference<List<WfNode>>() { });
        } catch (JsonProcessingException e) {
            log.warn("流程节点快照解析失败，回退到当前定义：{}", instance.getId(), e);
            return nodesOf(instance.getDefId());
        }
    }

    private void finishApproved(WfInstance instance, WfBizHandler handler) {
        instance.setStatus(WfStatus.APPROVED.name());
        instance.setFinishedAt(LocalDateTime.now());
        instance.setCurrentNodeName("审批完成");
        instanceMapper.updateById(instance);
        handler.onApproved(instance.getBizId());
        log.info("审批通过：{} {}，{}", instance.getBizType(), instance.getBizNo(), instance.getTitle());
    }

    /**
     * 处理待办：带 status='PENDING' 条件的更新，影响行数为 0 说明这条待办已经被别人处理了。
     * 并签、会签、以及用户连点两次，都靠这一层兜住。
     */
    private void markHandled(WfTask task, WfTaskStatus status, String comment, LoginUser user, String rejectMode) {
        int updated = taskMapper.handlePending(task.getId(), status.name(), comment, LocalDateTime.now(),
                user.getUserId(), displayName(user), rejectMode);
        if (updated == 0) {
            throw BizException.of(ErrorCode.WF_TASK_HANDLED);
        }
        task.setStatus(status.name());
        task.setComment(comment);
        task.setHandledBy(user.getUserId());
        task.setHandledByName(displayName(user));
        task.setRejectMode(rejectMode);
    }

    private void cancelSiblings(Long instanceId, Integer seqNo) {
        WfTask patch = new WfTask();
        patch.setStatus(WfTaskStatus.CANCELLED.name());
        taskMapper.update(patch, new QueryWrapper<WfTask>()
                .eq("instance_id", instanceId)
                .eq("seq_no", seqNo)
                .eq("status", WfTaskStatus.PENDING.name()));
    }

    private void cancelAllPending(Long instanceId) {
        WfTask patch = new WfTask();
        patch.setStatus(WfTaskStatus.CANCELLED.name());
        taskMapper.update(patch, new QueryWrapper<WfTask>()
                .eq("instance_id", instanceId)
                .eq("status", WfTaskStatus.PENDING.name()));
    }

    /** 当前节点之前的那个节点；首节点驳回时返回 null。 */
    private WfNode previousNode(List<WfNode> nodes, Integer seqNo) {
        if (seqNo == null) {
            return null;
        }
        return nodes.stream()
                .filter(n -> n.getSeqNo() != null && n.getSeqNo() < seqNo)
                .max((a, b) -> Integer.compare(a.getSeqNo(), b.getSeqNo()))
                .orElse(null);
    }

    /** 上一节点是否还有人能批：复用同一套"去申请人 + 回落管理员"的解析，空则退回整单 */
    private boolean hasAssignees(WfNode node, WfInstance instance) {
        return !effectiveAssignees(node, instance.getApplicantId()).isEmpty();
    }

    /**
     * 审批详情只对"申请人、经手人、流程管理员"可见。
     * 没有这层校验，同租户任何一个账号都能翻别人的单据金额和审批意见。
     */
    private void requireVisible(WfInstance instance, List<WfTask> tasks) {
        if (canView(instance, tasks)) {
            return;
        }
        throw BizException.of(ErrorCode.FORBIDDEN, "只能查看自己发起或参与审批的单据");
    }

    private boolean canView(WfInstance instance, List<WfTask> tasks) {
        Long me = SecurityUtils.currentUserId();
        if (me.equals(instance.getApplicantId())) {
            return true;
        }
        if (tasks.stream().anyMatch(t -> me.equals(t.getAssigneeId()) || me.equals(t.getHandledBy()))) {
            return true;
        }
        LoginUser user = SecurityUtils.currentUser();
        return user.getPermissions() != null && user.getPermissions().contains("wf:config");
    }

    private WfTask requireMyPendingTask(Long taskId) {
        WfTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "待办不存在");
        }
        if (!WfTaskStatus.PENDING.name().equals(task.getStatus())) {
            throw BizException.of(ErrorCode.WF_TASK_HANDLED);
        }
        if (!SecurityUtils.currentUserId().equals(task.getAssigneeId())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "只能处理指派给自己的待办");
        }
        return task;
    }

    private WfInstance requireRunning(Long instanceId) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "审批实例不存在");
        }
        if (!WfStatus.RUNNING.name().equals(instance.getStatus())) {
            throw BizException.of(ErrorCode.WF_STATUS_INVALID, "该审批已结束");
        }
        return instance;
    }

    private List<WfNode> nodesOf(Long defId) {
        return nodeMapper.selectList(new QueryWrapper<WfNode>()
                .eq("def_id", defId).orderByAsc("seq_no"));
    }

    private WfBizHandler handlerOf(String bizType) {
        return handlerProvider.orderedStream()
                .filter(h -> h.bizType().equals(bizType))
                .findFirst()
                .orElseThrow(() -> BizException.of(ErrorCode.WF_BIZ_NOT_SUPPORTED, "业务类型 " + bizType + " 未接入审批"));
    }

    private String displayName(LoginUser user) {
        return StringUtils.hasText(user.getRealName()) ? user.getRealName() : user.getUsername();
    }

    private PageResult<WfTaskVO> toVOPage(IPage<WfTask> page) {
        List<Long> instanceIds = page.getRecords().stream().map(WfTask::getInstanceId).distinct().toList();
        Map<Long, WfInstance> instances = instanceIds.isEmpty() ? Map.of()
                : instanceMapper.selectBatchIds(instanceIds).stream()
                .collect(Collectors.toMap(WfInstance::getId, i -> i));
        return PageResult.of(page, task -> toVO(task, instances.get(task.getInstanceId())));
    }

    private WfTaskVO toVO(WfTask task, WfInstance instance) {
        WfTaskVO vo = new WfTaskVO();
        vo.setId(task.getId());
        vo.setInstanceId(task.getInstanceId());
        vo.setSeqNo(task.getSeqNo());
        vo.setNodeName(task.getNodeName());
        vo.setStatus(task.getStatus());
        vo.setComment(task.getComment());
        vo.setHandledAt(task.getHandledAt());
        vo.setHandledByName(task.getHandledByName());
        vo.setAssigneeName(task.getAssigneeName());
        vo.setRejectMode(task.getRejectMode());
        vo.setCreatedAt(task.getCreatedAt());
        vo.setRemindCount(task.getRemindCount() == null ? 0 : task.getRemindCount());
        vo.setLastRemindAt(task.getLastRemindAt());
        // 超时时长只在"还挂着且确实超了阈值"时给：没超时的待办不该背一个 0 上去
        if (overdueHours > 0 && WfTaskStatus.PENDING.name().equals(task.getStatus())
                && task.getCreatedAt() != null) {
            long waited = ChronoUnit.HOURS.between(task.getCreatedAt(), LocalDateTime.now());
            if (waited >= overdueHours) {
                vo.setOverdueHours(waited);
            }
        }
        if (instance != null) {
            vo.setBizId(instance.getBizId());
            vo.setBizType(instance.getBizType());
            vo.setBizTypeLabel(WfBizType.labelOf(instance.getBizType()));
            vo.setBizNo(instance.getBizNo());
            vo.setTitle(instance.getTitle());
            vo.setAmount(instance.getAmount());
            vo.setApplicantName(instance.getApplicantName());
            vo.setInstanceStatus(instance.getStatus());
            vo.setCurrentNodeName(instance.getCurrentNodeName());
        }
        return vo;
    }
}