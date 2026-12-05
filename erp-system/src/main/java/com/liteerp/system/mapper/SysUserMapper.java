package com.liteerp.system.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.system.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 登录专用查询：此刻还没有租户上下文，必须绕过租户插件。
     * 依赖 username 全局唯一约束保证结果唯一。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("select * from sys_user where username = #{username} and deleted = 0 limit 1")
    SysUser selectByUsernameIgnoreTenant(@Param("username") String username);

    /**
     * 按"账号 + 账套编码"定位用户。
     *
     * <p>v1.5.0 把用户名唯一性从全局改成租户内之后，{@code username} 不再能唯一确定一个人，
     * 登录必须允许带账套编码，否则同名账号会登进别人的账套。</p>
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            select u.* from sys_user u
            join sys_tenant t on t.id = u.tenant_id
            where u.username = #{username} and t.code = #{tenantCode}
              and u.deleted = 0 and t.deleted = 0
            limit 1
            """)
    SysUser selectByUsernameAndTenantCode(@Param("username") String username,
                                          @Param("tenantCode") String tenantCode);

    @InterceptorIgnore(tenantLine = "true")
    @Select("select count(1) from sys_user where username = #{username} and deleted = 0")
    long countByUsernameIgnoreTenant(@Param("username") String username);

    /** 实体不承载 tenantId，这里单独读取，登录后立即写入上下文 */
    @InterceptorIgnore(tenantLine = "true")
    @Select("select tenant_id from sys_user where id = #{id}")
    Long selectTenantId(@Param("id") Long id);

    @Select("""
            select r.code from sys_role r
            join sys_user_role ur on ur.role_id = r.id
            where ur.user_id = #{userId} and r.deleted = 0 and ur.deleted = 0
            """)
    List<String> selectRoleCodes(@Param("userId") Long userId);
}