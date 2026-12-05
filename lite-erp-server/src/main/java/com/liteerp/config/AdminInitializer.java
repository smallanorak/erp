package com.liteerp.config;

import com.liteerp.system.service.TenantProvisionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * 首启初始化：默认租户、内置角色、管理员账号。
 *
 * <p>角色与授权矩阵统一由 {@link TenantProvisionService} 维护，这里只负责
 * "默认租户"和"默认管理员"这两件只跟首启有关的事。</p>
 *
 * <p>口令策略（v1.5.1 起）：
 * <ul>
 *   <li>开发 profile：没有 LITEERP_ADMIN_PASSWORD 就用 admin123，方便一条命令试用；</li>
 *   <li>生产 profile：没有该环境变量就生成一次性随机口令，只在启动日志里打印一次，
 *       并置 must_change_pwd=1 强制首次登录改密；</li>
 *   <li>任何 profile 都不再把口令写死在代码里当"生产默认值"。</li>
 * </ul></p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private static final long DEFAULT_TENANT_ID = 1L;
    private static final String DEV_PASSWORD = "admin123";
    private static final String PASSWORD_CHARS =
            "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final TenantProvisionService provisionService;
    private final Environment environment;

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
                DEFAULT_TENANT_ID, "demo", "默认账套", 1, "STANDARD", "管理员",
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

        boolean production = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        String fromEnv = System.getenv("LITEERP_ADMIN_PASSWORD");
        boolean generated = false;
        String rawPassword;
        if (fromEnv != null && !fromEnv.isBlank()) {
            rawPassword = fromEnv;
        } else if (production) {
            rawPassword = randomPassword();
            generated = true;
        } else {
            rawPassword = DEV_PASSWORD;
        }
        // 生产环境或随机口令：强制首次登录改密；开发默认口令不打断试用
        int mustChange = (production || generated) ? 1 : 0;

        Long adminId = 7001L;
        jdbcTemplate.update("""
                        insert into sys_user(id, tenant_id, username, password, real_name, status, is_admin,
                                             must_change_pwd, created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,?,?,?,?,0)
                        """,
                adminId, DEFAULT_TENANT_ID, "admin", passwordEncoder.encode(rawPassword),
                "系统管理员", 1, 1, mustChange, LocalDateTime.now(), LocalDateTime.now());

        Long adminRoleId = jdbcTemplate.queryForObject(
                "select id from sys_role where tenant_id = ? and code = 'ADMIN'", Long.class, DEFAULT_TENANT_ID);
        jdbcTemplate.update("""
                        insert into sys_user_role(id, tenant_id, user_id, role_id, created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,0)
                        """,
                8001L, DEFAULT_TENANT_ID, adminId, adminRoleId,
                LocalDateTime.now(), LocalDateTime.now());

        if (generated) {
            // 容器里没有别的下发通道，随机口令只能打印一次；它同时被标记为必须改密
            log.warn("=====================================================");
            log.warn("初始管理员已创建：admin / {}", rawPassword);
            log.warn("这是随机生成的一次性口令，仅本次启动打印。登录后必须修改。");
            log.warn("如需固定口令，请设置环境变量 LITEERP_ADMIN_PASSWORD 后删除库重新初始化。");
            log.warn("=====================================================");
        } else if (production) {
            log.warn("初始管理员已创建：admin（口令来自 LITEERP_ADMIN_PASSWORD），首次登录须修改密码");
        } else {
            log.info("初始管理员已创建：admin / {}（开发默认口令，生产 profile 下不再使用）", DEV_PASSWORD);
        }
    }

    private String randomPassword() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }
}