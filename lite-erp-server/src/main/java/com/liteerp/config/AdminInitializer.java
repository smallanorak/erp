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
import java.util.List;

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
    /** 公开演示站专用口令，固定值方便访客登录；只绑只读角色，不构成生产凭据 */
    private static final String DEMO_PASSWORD = "demo123456";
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
        ensureOtherTenants();
        ensureAdmin();
        ensureDemo();
    }

    /**
     * 存量租户补齐：升级后新增的角色（部门经理、普通员工）和权限码要一起下发，
     * 否则老租户登录进去看不到审批中心，也没法把人配成部门经理。
     */
    private void ensureOtherTenants() {
        List<Long> tenantIds = jdbcTemplate.queryForList(
                "select id from sys_tenant where deleted = 0", Long.class);
        for (Long tenantId : tenantIds) {
            if (tenantId != null && tenantId != DEFAULT_TENANT_ID) {
                provisionService.ensureBase(tenantId);
            }
        }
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

    /**
     * 演示访客账号：固定口令，绑定只读 VIEWER 角色。
     *
     * <p>公开演示站需要一个谁都能登录的账号，但不能让它改数据，所以单独建一个 demo 账号
     * 并只给浏览权限。口令写死在这里是有意为之——它只用于公开演示，不是生产凭据；
     * 正式部署不需要演示账号时，删掉 {@link #run} 里的这一行即可。</p>
     */
    private void ensureDemo() {
        Long count = jdbcTemplate.queryForObject(
                "select count(1) from sys_user where tenant_id = ? and username = 'demo'",
                Long.class, DEFAULT_TENANT_ID);
        if (count != null && count > 0) {
            return;
        }
        Long demoId = jdbcTemplate.queryForObject(
                "select coalesce(max(id), 0) + 1 from sys_user", Long.class);
        jdbcTemplate.update("""
                        insert into sys_user(id, tenant_id, username, password, real_name, status, is_admin,
                                             must_change_pwd, created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,?,?,?,?,0)
                        """,
                demoId, DEFAULT_TENANT_ID, "demo", passwordEncoder.encode(DEMO_PASSWORD),
                "演示账号", 1, 0, 0, LocalDateTime.now(), LocalDateTime.now());

        List<Long> viewerRoleIds = jdbcTemplate.queryForList(
                "select id from sys_role where tenant_id = ? and code = 'VIEWER' and deleted = 0",
                Long.class, DEFAULT_TENANT_ID);
        if (viewerRoleIds.isEmpty()) {
            log.warn("VIEWER 角色不存在，演示账号已创建但未绑定角色");
            return;
        }
        Long userRoleId = jdbcTemplate.queryForObject(
                "select coalesce(max(id), 0) + 1 from sys_user_role", Long.class);
        jdbcTemplate.update("""
                        insert into sys_user_role(id, tenant_id, user_id, role_id, created_at, updated_at, deleted)
                        values(?,?,?,?,?,?,0)
                        """,
                userRoleId, DEFAULT_TENANT_ID, demoId, viewerRoleIds.get(0),
                LocalDateTime.now(), LocalDateTime.now());
        log.info("演示账号已创建：demo / {}（只读访客，绑定 VIEWER 角色）", DEMO_PASSWORD);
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