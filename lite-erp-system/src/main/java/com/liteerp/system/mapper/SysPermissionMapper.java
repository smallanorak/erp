package com.liteerp.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.system.entity.SysPermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysPermissionMapper extends BaseMapper<SysPermission> {

    /**
     * 某人实际拥有的权限码（经角色）。手写 SQL 必须自带 tenant_id：
     * 租户插件对多表 join 的注入不可完全信任，跨租户泄露的代价太大。
     */
    @Select("""
            select distinct p.code from sys_permission p
            join sys_role_permission rp on rp.permission_id = p.id
            join sys_user_role ur on ur.role_id = rp.role_id
            where ur.user_id = #{userId}
              and p.tenant_id = #{tenantId} and rp.tenant_id = #{tenantId} and ur.tenant_id = #{tenantId}
              and p.deleted = 0 and rp.deleted = 0 and ur.deleted = 0
            """)
    List<String> selectCodesByUserId(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Select("""
            select distinct p.code from sys_permission p
            where p.tenant_id = #{tenantId} and p.deleted = 0
            """)
    List<String> selectAllCodes(@Param("tenantId") Long tenantId);

    @Select("""
            select p.id from sys_permission p
            join sys_role_permission rp on rp.permission_id = p.id
            where rp.role_id = #{roleId} and rp.tenant_id = #{tenantId}
              and p.tenant_id = #{tenantId} and rp.deleted = 0 and p.deleted = 0
            """)
    List<Long> selectIdsByRoleId(@Param("tenantId") Long tenantId, @Param("roleId") Long roleId);
}