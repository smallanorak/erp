package com.liteerp.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.context.TenantContext;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.workflow.core.WfAssigneeResolver;
import com.liteerp.workflow.dto.WfDefinitionRequest;
import com.liteerp.workflow.dto.WfDefinitionVO;
import com.liteerp.workflow.entity.WfDefinition;
import com.liteerp.workflow.entity.WfInstance;
import com.liteerp.workflow.entity.WfNode;
import com.liteerp.workflow.enums.WfBizType;
import com.liteerp.workflow.enums.WfOperatorType;
import com.liteerp.workflow.enums.WfStatus;
import com.liteerp.workflow.mapper.WfDefinitionMapper;
import com.liteerp.workflow.mapper.WfInstanceMapper;
import com.liteerp.workflow.mapper.WfNodeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 流程配置。一个业务类型只允许一条启用中的流程，避免"两张流程都能匹配"的歧义。
 */
@Service
@RequiredArgsConstructor
public class WfDefinitionService {

    private final WfDefinitionMapper definitionMapper;
    private final WfNodeMapper nodeMapper;
    private final WfInstanceMapper instanceMapper;
    private final WfAssigneeResolver assigneeResolver;
    private final JdbcTemplate jdbcTemplate;

    public List<WfDefinitionVO> list() {
        List<WfDefinition> defs = definitionMapper.selectList(
                new QueryWrapper<WfDefinition>().orderByAsc("biz_type"));
        if (defs.isEmpty()) {
            return List.of();
        }
        // 一次把节点全查回来再分组，避免每条流程各查一次（配置页只有几条，但没理由留 N+1）
        List<Long> ids = defs.stream().map(WfDefinition::getId).toList();
        Map<Long, List<WfNode>> nodesByDef = nodeMapper.selectList(
                        new QueryWrapper<WfNode>().in("def_id", ids).orderByAsc("seq_no"))
                .stream().collect(Collectors.groupingBy(WfNode::getDefId));

        List<WfDefinitionVO> result = new ArrayList<>();
        for (WfDefinition def : defs) {
            WfDefinitionVO vo = toVO(def);
            vo.setNodes(nodesByDef.getOrDefault(def.getId(), List.of()));
            result.add(vo);
        }
        return result;
    }

    public WfDefinitionVO detail(Long id) {
        WfDefinition def = definitionMapper.selectById(id);
        if (def == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "流程不存在");
        }
        return toVO(def);
    }

    /** 业务类型下拉：只给还没被占用的类型（编辑时把当前这条排除掉） */
    public List<WfBizType> bizTypes(Long excludeDefId) {
        Set<String> used = definitionMapper.selectList(
                        new QueryWrapper<WfDefinition>().select("id", "biz_type"))
                .stream()
                .filter(d -> excludeDefId == null || !excludeDefId.equals(d.getId()))
                .map(WfDefinition::getBizType)
                .collect(Collectors.toCollection(HashSet::new));
        return Arrays.stream(WfBizType.values())
                .filter(type -> !used.contains(type.name()))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long save(WfDefinitionRequest request) {
        validateNodes(request.getNodes());

        WfDefinition sameBiz = definitionMapper.selectOne(new QueryWrapper<WfDefinition>()
                .eq("biz_type", request.getBizType()).last("limit 1"));
        if (sameBiz != null && !sameBiz.getId().equals(request.getId())) {
            throw BizException.of(ErrorCode.PARAM_ERROR,
                    "业务类型 " + WfBizType.labelOf(request.getBizType()) + " 已有流程「" + sameBiz.getName() + "」");
        }
        // 编码是配置页里唯一能一眼识别的标识，重复了排查只能靠 id
        WfDefinition sameCode = definitionMapper.selectOne(new QueryWrapper<WfDefinition>()
                .eq("code", request.getCode().trim()).last("limit 1"));
        if (sameCode != null && !sameCode.getId().equals(request.getId())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "流程编码已被「" + sameCode.getName() + "」占用");
        }

        WfDefinition def;
        boolean isNew = request.getId() == null;
        if (isNew) {
            def = new WfDefinition();
        } else {
            def = definitionMapper.selectById(request.getId());
            if (def == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "流程不存在");
            }
            // 有单据正在走这条流程时不允许改节点，否则在途单据可能命中不存在的节点
            Long running = instanceMapper.selectCount(new QueryWrapper<WfInstance>()
                    .eq("def_id", def.getId()).eq("status", WfStatus.RUNNING.name()));
            if (running != null && running > 0) {
                throw BizException.of(ErrorCode.WF_STATUS_INVALID,
                        "该流程还有 " + running + " 张单据在审批中，请等处理完再改");
            }
        }

        def.setCode(request.getCode().trim());
        def.setName(request.getName().trim());
        def.setBizType(request.getBizType());
        def.setMinAmount(request.getMinAmount() == null ? BigDecimal.ZERO : request.getMinAmount());
        def.setEnabled(request.getEnabled() == null ? 1 : request.getEnabled());
        def.setRemark(request.getRemark());
        if (isNew) {
            definitionMapper.insert(def);
        } else {
            definitionMapper.updateById(def);
        }

        // 节点整体替换：配置页是"整条流程一起保存"的交互，逐节点 diff 只会把代码写复杂
        nodeMapper.delete(new QueryWrapper<WfNode>().eq("def_id", def.getId()));
        int seq = 1;
        for (WfDefinitionRequest.Node row : request.getNodes()) {
            WfNode node = new WfNode();
            node.setDefId(def.getId());
            node.setSeqNo(seq++);
            node.setName(row.getName().trim());
            node.setOperatorType(row.getOperatorType());
            node.setOperatorValue(normalizeValue(row.getOperatorType(), row.getOperatorValue()));
            node.setOperatorLabel(resolveLabel(row));
            node.setApproveMode("ALL".equals(row.getApproveMode()) ? "ALL" : "ANY");
            nodeMapper.insert(node);
        }
        return def.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void remove(Long id) {
        Long running = instanceMapper.selectCount(new QueryWrapper<WfInstance>()
                .eq("def_id", id).eq("status", WfStatus.RUNNING.name()));
        if (running != null && running > 0) {
            throw BizException.of(ErrorCode.WF_STATUS_INVALID, "该流程还有单据在审批中，不能删除");
        }
        nodeMapper.delete(new QueryWrapper<WfNode>().eq("def_id", id));
        definitionMapper.deleteById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void toggle(Long id, Integer enabled) {
        WfDefinition def = definitionMapper.selectById(id);
        if (def == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "流程不存在");
        }
        def.setEnabled(enabled == null || enabled == 0 ? 0 : 1);
        definitionMapper.updateById(def);
    }

    private void validateNodes(List<WfDefinitionRequest.Node> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "至少配置一个审批节点");
        }
        for (WfDefinitionRequest.Node node : nodes) {
            String type = node.getOperatorType();
            if (!WfOperatorType.ROLE.name().equals(type)
                    && !WfOperatorType.USER.name().equals(type)
                    && !WfOperatorType.DEPT_MANAGER.name().equals(type)) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "节点「" + node.getName() + "」的操作人类型不合法");
            }
            if (!WfOperatorType.DEPT_MANAGER.name().equals(type)
                    && !StringUtils.hasText(node.getOperatorValue())) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "节点「" + node.getName() + "」需要指定操作人");
            }
            // 配了不存在的角色/人员，运行期会静默回落管理员，配置错误必须在这里挡住
            if (WfOperatorType.USER.name().equals(type)) {
                Long userId;
                try {
                    userId = Long.parseLong(node.getOperatorValue().trim());
                } catch (NumberFormatException e) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "节点「" + node.getName() + "」的人员配置非法");
                }
                Integer alive = jdbcTemplate.queryForObject(
                        "select count(1) from sys_user where id = ? and tenant_id = ? and deleted = 0 and status = 1",
                        Integer.class, userId, currentTenant());
                if (alive == null || alive == 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR,
                            "节点「" + node.getName() + "」指定的人员不存在或已停用");
                }
            }
            if (WfOperatorType.ROLE.name().equals(type)) {
                Integer exists = jdbcTemplate.queryForObject(
                        "select count(1) from sys_role where code = ? and tenant_id = ? and deleted = 0",
                        Integer.class, node.getOperatorValue().trim(), currentTenant());
                if (exists == null || exists == 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "节点「" + node.getName() + "」指定的角色不存在");
                }
            }
        }
    }

    private Long currentTenant() {
        Long tenantId = TenantContext.getTenantId();
        return tenantId == null ? 0L : tenantId;
    }

    private String normalizeValue(String type, String value) {
        if (WfOperatorType.DEPT_MANAGER.name().equals(type)) {
            return null;
        }
        return value == null ? null : value.trim();
    }

    private String resolveLabel(WfDefinitionRequest.Node row) {
        String label = assigneeResolver.label(row.getOperatorType(), row.getOperatorValue());
        if (StringUtils.hasText(label)) {
            return label;
        }
        return StringUtils.hasText(row.getOperatorLabel()) ? row.getOperatorLabel() : row.getOperatorType();
    }

    private WfDefinitionVO toVO(WfDefinition def) {
        WfDefinitionVO vo = new WfDefinitionVO();
        vo.setId(def.getId());
        vo.setCode(def.getCode());
        vo.setName(def.getName());
        vo.setBizType(def.getBizType());
        vo.setBizTypeLabel(WfBizType.labelOf(def.getBizType()));
        vo.setMinAmount(def.getMinAmount());
        vo.setEnabled(def.getEnabled());
        vo.setRemark(def.getRemark());
        vo.setNodes(nodeMapper.selectList(new QueryWrapper<WfNode>()
                .eq("def_id", def.getId()).orderByAsc("seq_no")));
        return vo;
    }
}