package com.liteerp.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.system.entity.SysRolePermission;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SysRolePermissionMapper extends BaseMapper<SysRolePermission> {

    /**
     * 重新授权前物理清空。这里必须物理删：表上有 (role_id, permission_id) 唯一索引，
     * 若走逻辑删除，同一对角色-权限再插入时会撞索引。
     */
    @Delete("delete from sys_role_permission where tenant_id = #{tenantId} and role_id = #{roleId}")
    int deleteByRolePhysically(@Param("tenantId") Long tenantId, @Param("roleId") Long roleId);
}