package com.liteerp.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.system.dto.DeptTreeNode;
import com.liteerp.system.entity.SysDept;
import com.liteerp.system.entity.SysEmployee;
import com.liteerp.system.entity.SysUser;
import com.liteerp.system.mapper.SysDeptMapper;
import com.liteerp.system.mapper.SysEmployeeMapper;
import com.liteerp.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 部门维护。部门负责人是审批链"部门经理"节点的解析来源，所以这里必须能选到具体的人。
 */
@Service
@RequiredArgsConstructor
public class SysDeptService extends ServiceImpl<SysDeptMapper, SysDept> {

    private final SysUserMapper userMapper;
    private final SysEmployeeMapper employeeMapper;

    public List<SysDept> listAll() {
        return list(new LambdaQueryWrapper<SysDept>()
                .orderByAsc(SysDept::getSortNo).orderByAsc(SysDept::getId));
    }

    /**
     * 组织架构树：一次查全量再在内存里拼，部门是小表（几十条），
     * 递归查库反而会变成 N+1。
     */
    public List<DeptTreeNode> tree() {
        List<SysDept> all = listAll();
        Map<Long, DeptTreeNode> nodes = new LinkedHashMap<>();
        for (SysDept dept : all) {
            nodes.put(dept.getId(), DeptTreeNode.of(dept));
        }
        List<DeptTreeNode> roots = new ArrayList<>();
        for (DeptTreeNode node : nodes.values()) {
            DeptTreeNode parent = node.getParentId() == null ? null : nodes.get(node.getParentId());
            if (parent == null) {
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }
        return roots;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long saveDept(SysDept dept) {
        if (!StringUtils.hasText(dept.getCode()) || !StringUtils.hasText(dept.getName())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "部门编码与名称不能为空");
        }
        LambdaQueryWrapper<SysDept> duplicate = new LambdaQueryWrapper<SysDept>()
                .eq(SysDept::getCode, dept.getCode().trim());
        if (dept.getId() != null) {
            duplicate.ne(SysDept::getId, dept.getId());
        }
        if (count(duplicate) > 0) {
            throw BizException.of(ErrorCode.MASTER_DATA_DUPLICATE, "部门编码已存在：" + dept.getCode());
        }

        if (dept.getLeaderUserId() != null) {
            SysUser leader = userMapper.selectById(dept.getLeaderUserId());
            if (leader == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "部门负责人账号不存在");
            }
            dept.setLeaderName(StringUtils.hasText(leader.getRealName()) ? leader.getRealName() : leader.getUsername());
        } else {
            dept.setLeaderName(null);
        }

        dept.setCode(dept.getCode().trim());
        dept.setName(dept.getName().trim());
        if (dept.getParentId() == null) {
            dept.setParentId(0L);
        }
        // 父部门不能是自己，也不能是自己的子孙：否则部门树成环，
        // 审批链"上探上级主管"会绕圈，前端树组件也会渲染不出来
        if (dept.getId() != null && dept.getId().equals(dept.getParentId())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "上级部门不能是自己");
        }
        if (dept.getParentId() != 0L && dept.getId() != null && isDescendant(dept.getParentId(), dept.getId())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "上级部门不能是自己的下级部门");
        }
        if (dept.getSortNo() == null) {
            dept.setSortNo(0);
        }
        if (dept.getStatus() == null) {
            dept.setStatus(1);
        }
        if (dept.getId() == null) {
            save(dept);
        } else {
            updateById(dept);
        }
        return dept.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDept(Long id) {
        Long children = count(new LambdaQueryWrapper<SysDept>().eq(SysDept::getParentId, id));
        if (children != null && children > 0) {
            throw BizException.of(ErrorCode.MASTER_DATA_IN_USE, "该部门下还有 " + children + " 个子部门，请先处理");
        }
        Long members = employeeMapper.selectCount(new LambdaQueryWrapper<SysEmployee>()
                .eq(SysEmployee::getDeptId, id));
        if (members != null && members > 0) {
            throw BizException.of(ErrorCode.MASTER_DATA_IN_USE, "该部门还有 " + members + " 名员工，不能删除");
        }
        removeById(id);
    }

    /** candidate 是否是 deptId 的子孙：从 candidate 往上找，找得到就说明成环。 */
    private boolean isDescendant(Long candidate, Long deptId) {
        Long current = candidate;
        for (int depth = 0; depth < 20 && current != null && current > 0; depth++) {
            if (current.equals(deptId)) {
                return true;
            }
            SysDept dept = getById(current);
            current = dept == null ? null : dept.getParentId();
        }
        return false;
    }
}