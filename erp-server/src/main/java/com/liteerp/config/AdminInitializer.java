package com.liteerp.config;

import com.liteerp.system.service.TenantProvisionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 首启初始化：默认租户、内置角色、管理员账号。
 *
 * <p>角色与授权矩阵统一由 {@link TenantProvisionService} 维护，这里只负责
 * "默认租户"和"默认管理员"这两件只跟首启有关的事。放在代码里而不是 SQL 里，
 * 是因为 BCrypt 盐值必须运行时生成，且密码可通过环境变量覆盖，
 * 避免开源项目里出现"默认弱口令"的隐藏风险。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private static final long DEFAULT_TENANT_ID = 1L;

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final TenantProvisionService provisionService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        ensureTenant();
        provisionService.ensureBase(DEFAULT_TENANT_ID);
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