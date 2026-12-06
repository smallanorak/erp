package com.liteerp.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.security.SecurityUtils;
import com.liteerp.system.dto.UserSaveRequest;
import com.liteerp.system.dto.UserVO;
import com.liteerp.system.entity.SysRole;
import com.liteerp.system.entity.SysUser;
import com.liteerp.system.entity.SysUserRole;
import com.liteerp.system.mapper.SysRoleMapper;
import com.liteerp.system.mapper.SysUserMapper;
import com.liteerp.system.mapper.SysUserRoleMapper;
import com.liteerp.workflow.service.WfEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SysUserService extends ServiceImpl<SysUserMapper, SysUser> {

    private static final String DEFAULT_PASSWORD = "123456";

    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final WfEngineService wfEngineService;

    public PageResult<UserVO> pageUsers(PageQuery query) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getRealName, kw));
        }
        wrapper.orderByDesc(SysUser::getCreatedAt);
        Page<SysUser> page = page(new Page<>(query.getPage(), query.getSize()), wrapper);

        List<Long> userIds = page.getRecords().stream().map(SysUser::getId).toList();
        Map<Long, List<Long>> roleMap = loadRoleIds(userIds);
        Map<Long, String> roleNameMap = roleMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysRole::getId, SysRole::getName));

        return PageResult.of(page, user -> toVO(user, roleMap.get(user.getId()), roleNameMap));
    }

    /**
     * 下拉选人用：只返回 id / 账号 / 姓名，给审批节点"指定人"、部门负责人这类选择框。
     * 不含角色与权限，避免把用户管理的查询权限扩散到业务页面。
     */
    public List<UserVO> options(String keyword, String roleCode) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getStatus, 1);
        if (StringUtils.hasText(roleCode)) {
            // 先按角色筛人，再让人在结果里挑：配置审批节点时"先选部门主管，
            // 再选具体某一位"比在几百个账号里翻要快得多。
            SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                    .eq(SysRole::getCode, roleCode.trim()).last("limit 1"));
            if (role == null) {
                return List.of();
            }
            List<Long> userIds = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                            .eq(SysUserRole::getRoleId, role.getId()))
                    .stream().map(SysUserRole::getUserId).toList();
            if (userIds.isEmpty()) {
                return List.of();
            }
            wrapper.in(SysUser::getId, userIds);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getRealName, kw));
        }
        wrapper.orderByAsc(SysUser::getUsername).last("limit 200");
        return list(wrapper).stream().map(user -> {
            UserVO vo = new UserVO();
            vo.setId(user.getId());
            vo.setUsername(user.getUsername());
            vo.setRealName(user.getRealName());
            return vo;
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long saveUser(UserSaveRequest request) {
        boolean isNew = request.getId() == null;
        if (isNew) {
            if (!StringUtils.hasText(request.getPassword())) {
                request.setPassword(DEFAULT_PASSWORD);
            }
            if (baseMapper.countByUsernameIgnoreTenant(request.getUsername()) > 0) {
                throw BizException.of(ErrorCode.MASTER_DATA_DUPLICATE, "账号已存在");
            }
            SysUser user = new SysUser();
            user.setUsername(request.getUsername());
            user.setPassword(passwordEncoder.encode(request.getPassword()));
            copyProfile(request, user);
            user.setIsAdmin(0);
            save(user);
            bindRoles(user.getId(), request.getRoleIds());
            return user.getId();
        }

        SysUser exists = getById(request.getId());
        if (exists == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "用户不存在");
        }
        exists.setRealName(request.getRealName());
        exists.setPhone(request.getPhone());
        exists.setEmail(request.getEmail());
        int newStatus = request.getStatus() == null ? 1 : request.getStatus();
        // 停用前记下旧状态：只有"从启用到停用"这一次需要把待办交出去
        boolean disabling = exists.getStatus() != null && exists.getStatus() == 1 && newStatus == 0;
        exists.setStatus(newStatus);
        if (StringUtils.hasText(request.getPassword())) {
            exists.setPassword(passwordEncoder.encode(request.getPassword()));
        }
        updateById(exists);
        bindRoles(exists.getId(), request.getRoleIds());
        if (disabling) {
            // 账号一停，审批人解析就查不到他，名下待办必须当场移交，否则单据永久卡在审批中
            wfEngineService.handoverPendingOf(exists.getId(), "审批人账号已停用");
        }
        return exists.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        if (id.equals(SecurityUtils.currentUserId())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "不能删除当前登录账号");
        }
        SysUser user = getById(id);
        if (user == null) {
            return;
        }
        if (user.getIsAdmin() != null && user.getIsAdmin() == 1) {
            throw BizException.of(ErrorCode.FORBIDDEN, "租户管理员不可删除");
        }
        removeById(id);
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        // 账号已删，审批人解析同样查不到他，在途待办要先交出去再放手
        wfEngineService.handoverPendingOf(id, "审批人账号已删除");
    }

    public void resetPassword(Long id, String newPassword) {
        SysUser user = getById(id);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "用户不存在");
        }
        String pwd = StringUtils.hasText(newPassword) ? newPassword : DEFAULT_PASSWORD;
        user.setPassword(passwordEncoder.encode(pwd));
        updateById(user);
    }

    private void copyProfile(UserSaveRequest request, SysUser user) {
        user.setRealName(request.getRealName());
        user.setPhone(request.getPhone());
        user.setEmail(request.getEmail());
        user.setStatus(request.getStatus() == null ? 1 : request.getStatus());
    }

    private void bindRoles(Long userId, List<Long> roleIds) {
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        for (Long roleId : roleIds) {
            SysUserRole ur = new SysUserRole();
            ur.setUserId(userId);
            ur.setRoleId(roleId);
            userRoleMapper.insert(ur);
        }
    }

    private Map<Long, List<Long>> loadRoleIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<SysUserRole> links = userRoleMapper.selectList(
                new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getUserId, userIds));
        return links.stream().collect(Collectors.groupingBy(SysUserRole::getUserId,
                Collectors.mapping(SysUserRole::getRoleId, Collectors.toList())));
    }

    private UserVO toVO(SysUser user, List<Long> roleIds, Map<Long, String> roleNameMap) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setPhone(user.getPhone());
        vo.setEmail(user.getEmail());
        vo.setStatus(user.getStatus());
        vo.setIsAdmin(user.getIsAdmin());
        vo.setCreatedAt(user.getCreatedAt());
        List<Long> ids = roleIds == null ? new ArrayList<>() : roleIds;
        vo.setRoleIds(ids);
        vo.setRoleNames(ids.stream().map(roleNameMap::get).filter(java.util.Objects::nonNull).toList());
        return vo;
    }
}