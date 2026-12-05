package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * 把用户名唯一性从「全局」改成「租户内」。
 *
 * <p>V1 建表时写了 {@code create unique index uk_user_username on sys_user (username)}，
 * 在多租户下这是个真 bug：第二个租户开号时只要也想用 admin，就直接建号失败。
 * 跨租户隔离测试把它抓出来了。</p>
 *
 * <p>为什么用 Java 迁移而不是 SQL：删索引的语法 H2 和 MySQL 不通用
 * （H2 是 {@code drop index if exists x}，MySQL 必须 {@code drop index x on t} 且没有 IF EXISTS）。
 * 这是本项目第一条 Java 迁移，理由写在这里，避免后来人以为是偷懒。</p>
 */
public class V11__tenant_scoped_username extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String product = conn.getMetaData().getDatabaseProductName().toLowerCase();

        try (Statement st = conn.createStatement()) {
            if (product.contains("h2")) {
                st.execute("drop index if exists uk_user_username");
            } else if (product.contains("mysql") || product.contains("mariadb")) {
                if (indexExists(conn, "uk_user_username")) {
                    st.execute("drop index uk_user_username on sys_user");
                }
            } else {
                // 其他库保守处理：索引在就删，语法按 ANSI 试一次
                try {
                    st.execute("drop index uk_user_username");
                } catch (Exception ignored) {
                    // 索引不存在或方言不支持，继续建新索引；重复建索引会由下面的判断兜住
                }
            }

            if (!indexExists(conn, "uk_user_tenant_username")) {
                st.execute("create unique index uk_user_tenant_username on sys_user (tenant_id, username)");
            }
        }
    }

    private boolean indexExists(Connection conn, String indexName) {
        try {
            var meta = conn.getMetaData();
            // 不同库的表名大小写不一致，这里把 sys_user 的常见写法都试一遍
            for (String table : new String[]{"sys_user", "SYS_USER"}) {
                try (ResultSet rs = meta.getIndexInfo(conn.getCatalog(), null, table, false, false)) {
                    while (rs.next()) {
                        if (indexName.equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                            return true;
                        }
                    }
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}