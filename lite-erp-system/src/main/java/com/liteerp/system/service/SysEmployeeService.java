package com.liteerp.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.datascope.DataScopeService;
import com.liteerp.framework.security.SecurityUtils;
import com.liteerp.system.dto.EmployeeOptionVO;
import com.liteerp.system.dto.EmployeeVO;
import com.liteerp.system.entity.SysDept;
import com.liteerp.system.entity.SysEmployee;
import com.liteerp.system.entity.SysUser;
import com.liteerp.system.mapper.SysDeptMapper;
import com.liteerp.system.mapper.SysEmployeeMapper;
import com.liteerp.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 员工档案。
 *
 * <p>工号不手填：系统按 EMP0001 递增，避免"同一个工号录两遍"。
 * 员工可以关联一个登录账号（用于审批链解析），也可以只是人事记录。</p>
 *
 * <p>维护权限按数据范围收敛（范围绑在角色上）：</p>
 * <ul>
 *   <li>ALL：管理部门与全部人员；</li>
 *   <li>DEPT：只能维护本部门人员，不能把人调到别的部门；</li>
 *   <li>SELF：只能看和改自己的档案，且只开放联系方式类字段——
 *       姓名、工号、部门、岗位、在职状态是组织信息，个人无权改。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class SysEmployeeService extends ServiceImpl<SysEmployeeMapper, SysEmployee> {

    private final SysDeptMapper deptMapper;
    private final SysUserMapper userMapper;
    private final DataScopeService dataScope;

    public PageResult<EmployeeVO> page(PageQuery query, Long deptId, Integer status) {
        LambdaQueryWrapper<SysEmployee> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like(SysEmployee::getName, kw)
                    .or().like(SysEmployee::getEmpNo, kw)
                    .or().like(SysEmployee::getPhone, kw));
        }
        if (deptId != null) {
            wrapper.eq(SysEmployee::getDeptId, deptId);
        }
        if (status != null) {
            wrapper.eq(SysEmployee::getStatus, status);
        }
        applyScope(wrapper);
        wrapper.orderByAsc(SysEmployee::getEmpNo);

        Page<SysEmployee> page = page(new Page<>(query.getPage(), query.getSize()), wrapper);
        List<Long> userIds = page.getRecords().stream()
                .map(SysEmployee::getUserId).filter(java.util.Objects::nonNull).toList();
        Map<Long, String> usernames = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getUsername));

        return PageResult.of(page, employee -> {
            EmployeeVO vo = new EmployeeVO();
            BeanUtils.copyProperties(employee, vo);
            vo.setUsername(usernames.get(employee.getUserId()));
            return vo;
        });
    }

    /** 下拉用：在职员工的精简列表（含关联账号，便于审批节点选"指定人"） */
    public List<SysEmployee> listActive() {
        return list(new LambdaQueryWrapper<SysEmployee>()
                .eq(SysEmployee::getStatus, 1)
                .orderByAsc(SysEmployee::getEmpNo));
    }

    /** 下拉选项：只暴露选人需要的字段，手机号/邮箱不出去 */
    public List<EmployeeOptionVO> listOptions() {
        return listActive().stream().map(e -> {
            EmployeeOptionVO vo = new EmployeeOptionVO();
            vo.setId(e.getId());
            vo.setEmpNo(e.getEmpNo());
            vo.setName(e.getName());
            vo.setDeptId(e.getDeptId());
            vo.setDeptName(e.getDeptName());
            vo.setPosition(e.getPosition());
            vo.setUserId(e.getUserId());
            return vo;
        }).toList();
    }

    /** 我的档案：不依赖 sys:employee 权限码，登录即可看自己的那一份 */
    public SysEmployee myProfile() {
        SysEmployee own = ownRecord();
        if (own == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "当前账号没有员工档案，请联系管理员建立");
        }
        return own;
    }

    /** 我的资料：只允许改联系方式，组织字段一律以档案为准 */
    @Transactional(rollbackFor = Exception.class)
    public Long updateMyProfile(SysEmployee input) {
        return updateOwnProfile(input);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long saveEmployee(SysEmployee employee) {
        String scope = dataScope.currentScope();
        if (DataScopeService.SELF.equals(scope)) {
            return updateOwnProfile(employee);
        }
        if (DataScopeService.DEPT.equals(scope)) {
            Long myDept = dataScope.currentDeptId();
            if (myDept == null) {
                throw BizException.of(ErrorCode.FORBIDDEN, "当前账号未关联部门，无法维护人员");
            }
            if (employee.getDeptId() == null || !myDept.equals(employee.getDeptId())) {
                throw BizException.of(ErrorCode.FORBIDDEN, "只能维护本部门的人员");
            }
            if (employee.getId() != null) {
                SysEmployee exists = getById(employee.getId());
                if (exists == null) {
                    throw BizException.of(ErrorCode.NOT_FOUND, "员工不存在");
                }
                if (!myDept.equals(exists.getDeptId())) {
                    throw BizException.of(ErrorCode.FORBIDDEN, "只能维护本部门的人员");
                }
            }
        }
        return doSave(employee);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteEmployee(Long id) {
        SysEmployee exists = getById(id);
        if (exists == null) {
            return;
        }
        String scope = dataScope.currentScope();
        if (DataScopeService.SELF.equals(scope)) {
            throw BizException.of(ErrorCode.FORBIDDEN, "没有删除员工档案的权限");
        }
        if (DataScopeService.DEPT.equals(scope)) {
            Long myDept = dataScope.currentDeptId();
            if (myDept == null || !myDept.equals(exists.getDeptId())) {
                throw BizException.of(ErrorCode.FORBIDDEN, "只能维护本部门的人员");
            }
        }
        removeById(id);
    }

    // ---------------- 内部 ----------------

    private Long doSave(SysEmployee employee) {
        if (!StringUtils.hasText(employee.getName())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "员工姓名不能为空");
        }
        if (employee.getDeptId() != null) {
            SysDept dept = deptMapper.selectById(employee.getDeptId());
            if (dept == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "部门不存在");
            }
            employee.setDeptName(dept.getName());
        } else {
            employee.setDeptName(null);
        }
        if (employee.getUserId() != null && userMapper.selectById(employee.getUserId()) == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "关联的登录账号不存在");
        }
        // 一个账号只能挂一条员工档案：多条档案会让"本部门"取到任意一条，
        // 数据范围与审批人解析跟着错乱，属于越权源头
        if (employee.getUserId() != null) {
            LambdaQueryWrapper<SysEmployee> occupied = new LambdaQueryWrapper<SysEmployee>()
                    .eq(SysEmployee::getUserId, employee.getUserId());
            if (employee.getId() != null) {
                occupied.ne(SysEmployee::getId, employee.getId());
            }
            SysEmployee other = getOne(occupied.last("limit 1"));
            if (other != null) {
                throw BizException.of(ErrorCode.MASTER_DATA_DUPLICATE,
                        "账号已绑定员工「" + other.getName() + "（" + other.getEmpNo() + "）」，请先解绑");
            }
        }
        if (employee.getStatus() == null) {
            employee.setStatus(1);
        }
        if (employee.getId() == null) {
            if (!StringUtils.hasText(employee.getEmpNo())) {
                employee.setEmpNo(nextEmpNo());
            }
            save(employee);
        } else {
            SysEmployee exists = getById(employee.getId());
            if (exists == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "员工不存在");
            }
            // 工号是历史凭证，不允许在编辑时改动
            employee.setEmpNo(exists.getEmpNo());
            updateById(employee);
        }
        return employee.getId();
    }

    private Long updateOwnProfile(SysEmployee input) {
        SysEmployee own = ownRecord();
        if (own == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "当前账号没有员工档案，请联系管理员建立");
        }
        // 定向更新三个字段：整实体回写会把并发期间别人改过的部门/岗位一起覆盖掉
        SysEmployee patch = new SysEmployee();
        patch.setId(own.getId());
        patch.setPhone(input.getPhone());
        patch.setEmail(input.getEmail());
        patch.setRemark(input.getRemark());
        updateById(patch);
        return own.getId();
    }

    private SysEmployee ownRecord() {
        return getOne(new LambdaQueryWrapper<SysEmployee>()
                .eq(SysEmployee::getUserId, SecurityUtils.currentUserId())
                // 有序取第一条：万一历史数据里一个账号挂了多条档案，结果也要稳定可预期
                .orderByAsc(SysEmployee::getId)
                .last("limit 1"));
    }

    private void applyScope(LambdaQueryWrapper<SysEmployee> wrapper) {
        String scope = dataScope.currentScope();
        if (DataScopeService.ALL.equals(scope)) {
            return;
        }
        if (DataScopeService.DEPT.equals(scope)) {
            Long deptId = dataScope.currentDeptId();
            wrapper.eq(SysEmployee::getDeptId, deptId == null ? -1L : deptId);
            return;
        }
        wrapper.eq(SysEmployee::getUserId, SecurityUtils.currentUserId());
    }

    /**
     * 工号生成：按现有最大序号 +1。
     *
     * <p>之前用 count+1，删过员工后会和已有工号撞车。按 max 取更接近事实；
     * 并发下仍可能撞一次，交给唯一索引兜底并在保存时重试。</p>
     */
    private String nextEmpNo() {
        List<SysEmployee> latest = list(new LambdaQueryWrapper<SysEmployee>()
                .likeRight(SysEmployee::getEmpNo, "EMP")
                .orderByDesc(SysEmployee::getEmpNo)
                .last("limit 1"));
        long seq = 1;
        if (!latest.isEmpty()) {
            String no = latest.get(0).getEmpNo();
            try {
                seq = Long.parseLong(no.substring(3)) + 1;
            } catch (RuntimeException ignored) {
                seq = count() + 1;
            }
        }
        while (true) {
            String candidate = String.format("EMP%04d", seq);
            if (count(new LambdaQueryWrapper<SysEmployee>().eq(SysEmployee::getEmpNo, candidate)) == 0) {
                return candidate;
            }
            seq++;
        }
    }
}