package com.liteerp.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.system.entity.SysTenant;
import com.liteerp.system.mapper.SysTenantMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 租户管理。sys_tenant 在租户插件里是豁免表，因此这里的查询不需要带 tenant_id。
 *
 * <p>开通租户复用 {@link TenantProvisionService}，保证"新租户一登录就能用"——
 * 角色、授权、管理员一次到位，而不是让实施人员手工点几十个勾。</p>
 */
@Service
@RequiredArgsConstructor
public class SysTenantService {

    private final SysTenantMapper tenantMapper;
    private final TenantProvisionService provisionService;

    public PageResult<SysTenant> page(PageQuery query) {
        QueryWrapper<SysTenant> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("code", kw).or().like("name", kw)
                    .or().like("contact_name", kw).or().like("contact_phone", kw));
        }
        wrapper.orderByDesc("created_at");
        return PageResult.of(tenantMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public SysTenant detail(Long id) {
        SysTenant tenant = tenantMapper.selectById(id);
        if (tenant == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "租户不存在");
        }
        return tenant;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(TenantCreateRequest request) {
        if (!StringUtils.hasText(request.getCode()) || !StringUtils.hasText(request.getName())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "租户编码和名称不能为空");
        }
        String code = request.getCode().trim();
        if (!code.matches("[a-z0-9][a-z0-9_-]{1,31}")) {
            throw BizException.of(ErrorCode.PARAM_ERROR,
                    "租户编码只允许小写字母、数字、下划线和短横线，长度 2–32");
        }
        Long tenantId = provisionService.provision(code, request.getName().trim(),
                request.getPlan(), request.getContactName(), request.getContactPhone(),
                request.getAdminUsername(), request.getAdminPassword());

        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant != null && request.getExpireAt() != null) {
            tenant.setExpireAt(request.getExpireAt());
            tenantMapper.updateById(tenant);
        }
        return tenantId;
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        SysTenant tenant = detail(id);
        if (status == null || (status != 0 && status != 1)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "状态只能是 0（停用）或 1（启用）");
        }
        if (id == 1L && status == 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "默认演示租户不允许停用，否则谁也进不来");
        }
        tenant.setStatus(status);
        tenantMapper.updateById(tenant);
    }

    @Transactional(rollbackFor = Exception.class)
    public void renew(Long id, LocalDateTime expireAt) {
        SysTenant tenant = detail(id);
        tenant.setExpireAt(expireAt);
        tenantMapper.updateById(tenant);
    }

    @Data
    public static class TenantCreateRequest {
        private String code;
        private String name;
        private String plan;
        private String contactName;
        private String contactPhone;
        private LocalDateTime expireAt;
        /** 不填默认 admin */
        private String adminUsername;
        /** 不填默认 admin123，首次登录后强制修改 */
        private String adminPassword;
    }
}