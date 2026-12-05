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
        ensureRolePermissions();
    }

    /**
     * 内置角色的默认授权。
     *
     * <p>只在角色<b>尚无任何授权</b>时灌入，绝不覆盖管理员之后的手工调整——
     * 否则每次重启都会把精心配过的权限打回默认，这是最招人恨的一类 Bug。</p>
     *
     * <p>授权矩阵按真实岗位切：仓管能出入库但不能核销，会计能核销但不能改档案，
     * 采购员看不到往来账。红冲（pur:reverse / sal:reverse）默认只给管理员，
     * 因为它是"撤销一张已经动过库存的单据"，属于需要复核的动作。</p>
     */
    private void ensureRolePermissions() {
        record Grant(String roleCode, List<String> codes) {
        }
        List<String> all = List.of(
                "menu:dashboard", "menu:masterdata", "menu:purchase", "menu:sales",
                "menu:inventory", "menu:finance", "menu:system",
                "md:edit", "pur:order", "pur:receipt", "pur:reverse",
                "sal:order", "sal:shipment", "sal:reverse",
                "inv:view", "inv:adjust",
                "fin:view", "fin:settle", "fin:reverse", "fin:opening",
                "sys:user", "sys:role", "sys:audit");

        List<Grant> grants = List.of(
                new Grant("ADMIN", all),
                new Grant("PURCHASER", List.of(
                        "menu:dashboard", "menu:masterdata", "menu:purchase", "menu:inventory",
                        "md:edit", "pur:order", "pur:receipt", "inv:view")),
                new Grant("SALES", List.of(
                        "menu:dashboard", "menu:masterdata", "menu:sales", "menu:inventory",
                        "md:edit", "sal:order", "sal:shipment", "inv:view", "fin:view")),
                new Grant("WAREHOUSE", List.of(
                        "menu:dashboard", "menu:purchase", "menu:sales", "menu:inventory",
                        "pur:receipt", "sal:shipment", "inv:view", "inv:adjust")),
                new Grant("FINANCE", List.of(
                        "menu:dashboard", "menu:masterdata", "menu:finance", "menu:inventory",
                        "md:edit", "fin:view", "fin:settle", "fin:reverse", "fin:opening", "inv:view"))
        );

        long idSeq = 9200L;
        for (Grant grant : grants) {
            List<Long> roleIds = jdbcTemplate.query(
                    "select id from sys_role where tenant_id = ? and code = ? and deleted = 0",
                    (rs, i) -> rs.getLong(1), DEFAULT_TENANT_ID, grant.roleCode());
            if (roleIds.isEmpty()) {
                continue;
            }
            Long roleId = roleIds.get(0);
            Long count = jdbcTemplate.queryForObject(
                    "select count(1) from sys_role_permission where tenant_id = ? and role_id = ? and deleted = 0",
                    Long.class, DEFAULT_TENANT_ID, roleId);
            if (count != null && count > 0) {
                continue;
            }
            for (String code : grant.codes()) {
                List<Long> permIds = jdbcTemplate.query(
                        "select id from sys_permission where tenant_id = ? and code = ? and deleted = 0",
                        (rs, i) -> rs.getLong(1), DEFAULT_TENANT_ID, code);
                if (permIds.isEmpty()) {
                    log.warn("权限码 {} 不存在，跳过（可能是迁移未执行到 V6）", code);
                    continue;
                }
                jdbcTemplate.update("""
                                insert into sys_role_permission(id, tenant_id, role_id, permission_id,
                                                               created_at, updated_at, deleted)
                                values(?,?,?,?,?,?,0)
                                """,
                        idSeq++, DEFAULT_TENANT_ID, roleId, permIds.get(0),
                        LocalDateTime.now(), LocalDateTime.now());
            }
            log.info("已为角色 {} 初始化 {} 项默认权限", grant.roleCode(), grant.codes().size());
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