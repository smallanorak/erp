package com.liteerp.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首启初始化：默认租户、管理员账号、内置角色。
 *
 * <p>放在代码里而不是 SQL 里，是因为 BCrypt 盐值必须运行时生成，
 * 且密码可通过环境变量覆盖，避免开源项目里出现"默认弱口令"的隐藏风险。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private static final long DEFAULT_TENANT_ID = 1L;

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        ensureTenant();
        ensureRoles();
        ensureAdmin();
    }

    private void ensureTenant() {
        Long count = jdbcTemplate.queryForObject(
                "select count(1) from sys_tenant where id = ?", Long.class, DEFAULT_TENANT_ID);
        if (count != null && count > 0) {
            return;
        }
        jdbcTemplate.update("""
                        insert into sys_tenant(id, code, name, status, plan, contact_name, created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,?,?,0)
                        """,
                DEFAULT_TENANT_ID, "demo", "演示账套", 1, "STANDARD", "管理员",
                LocalDateTime.now(), LocalDateTime.now());
        log.info("已创建默认租户 demo（id={}）", DEFAULT_TENANT_ID);
    }

    private void ensureRoles() {
        record Role(String code, String name, String remark) {
        }
        List<Role> roles = List.of(
                new Role("ADMIN", "系统管理员", "全部权限"),
                new Role("PURCHASER", "采购员", "采购、供应商"),
                new Role("SALES", "销售员", "销售、客户"),
                new Role("WAREHOUSE", "仓管员", "库存、出入库"),
                new Role("FINANCE", "财务", "往来账、收付款")
        );
        long seq = 6001;
        for (Role role : roles) {
            Long count = jdbcTemplate.queryForObject(
                    "select count(1) from sys_role where tenant_id = ? and code = ?",
                    Long.class, DEFAULT_TENANT_ID, role.code());
            if (count != null && count > 0) {
                seq++;
                continue;
            }
            jdbcTemplate.update("""
                            insert into sys_role(id, tenant_id, code, name, remark, created_at, updated_at, deleted)
                            values(?,?,?,?,?,?,?,0)
                            """,
                    seq++, DEFAULT_TENANT_ID, role.code(), role.name(), role.remark(),
                    LocalDateTime.now(), LocalDateTime.now());
        }
    }

    private void ensureAdmin() {
        Long count = jdbcTemplate.queryForObject(
                "select count(1) from sys_user where tenant_id = ? and username = 'admin'",
                Long.class, DEFAULT_TENANT_ID);
        if (count != null && count > 0) {
            return;
        }
        String rawPassword = System.getenv().getOrDefault("LITEERP_ADMIN_PASSWORD", "admin123");
        Long adminId = 7001L;
        jdbcTemplate.update("""
                        insert into sys_user(id, tenant_id, username, password, real_name, status, is_admin,
                                             created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,?,?,?,0)
                        """,
                adminId, DEFAULT_TENANT_ID, "admin", passwordEncoder.encode(rawPassword),
                "系统管理员", 1, 1, LocalDateTime.now(), LocalDateTime.now());

        Long adminRoleId = jdbcTemplate.queryForObject(
                "select id from sys_role where tenant_id = ? and code = 'ADMIN'", Long.class, DEFAULT_TENANT_ID);
        jdbcTemplate.update("""
                        insert into sys_user_role(id, tenant_id, user_id, role_id, created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,0)
                        """,
                8001L, DEFAULT_TENANT_ID, adminId, adminRoleId,
                LocalDateTime.now(), LocalDateTime.now());

        log.info("=====================================================");
        log.info("初始管理员已创建：admin / {}", rawPassword);
        log.info("首次登录后请立即修改密码，生产环境务必设置环境变量 LITEERP_ADMIN_PASSWORD");
        log.info("=====================================================");
    }
}