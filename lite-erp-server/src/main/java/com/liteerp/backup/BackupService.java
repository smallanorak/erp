package com.liteerp.backup;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 在线备份。
 *
 * <p>这里不做定时任务，
 * 只解决两件事：管理员手点一次拿到一份可恢复的包；出事后按文档能装回去。
 *
 * <p>数据库两态：
 * <ul>
 *   <li>H2（单机 / 本地）：用 H2 自己的 {@code BACKUP TO}，在线一致，不用停服</li>
 *   <li>MySQL（生产）：优先调 {@code mysqldump}；没有就明确报错，不假装备份成功</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BackupService {

    /** 备份包里带行数的表：用于恢复后一眼确认"数据到底回来没有"。 */
    private static final List<String> COUNTED_TABLES = List.of(
            "sys_tenant", "sys_user", "md_material", "md_customer", "md_supplier", "md_warehouse",
            "inv_stock", "inv_txn", "sal_order", "pur_order", "fin_ar_ap", "fin_settlement");

    private final DataSource dataSource;
    private final ObjectMapper objectMapper;

    public record BackupFile(String fileName, byte[] content) {
    }

    public BackupFile create() throws IOException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        byte[] payload;
        String payloadName;
        try {
            String url = dataSource.getConnection().getMetaData().getURL();
            if (url.startsWith("jdbc:h2")) {
                payload = h2Backup();
                // BACKUP TO 出的是 zip；内存库退化成 SCRIPT TO 时是 .sql，扩展名要跟内容一致
                payloadName = isZip(payload) ? "database.zip" : "database.sql";
            } else if (url.startsWith("jdbc:mysql")) {
                payload = mysqlDump(url);
                payloadName = "database.sql";
            } else {
                throw new IllegalStateException("不支持的数据库类型：" + url.split(":")[1]);
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("备份失败：" + e.getMessage(), e);
        }

        byte[] manifest = objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsString(buildManifest()).getBytes(StandardCharsets.UTF_8);

        var out = new java.io.ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifest);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(payloadName));
            zip.write(payload);
            zip.closeEntry();
        }
        return new BackupFile("liteerp-backup-" + stamp + ".zip", out.toByteArray());
    }

    private static boolean isZip(byte[] bytes) {
        return bytes.length > 1 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    /**
     * 最近一次落盘的备份包（由 scripts/backup.py 写到仓库根的 backups/）。
     *
     * <p>页面上能看见"上次备份是什么时候"，比多一个下载按钮更有用——
     * 备份最怕的不是失败，是没人发现它已经三周没跑了。</p>
     */
    public Map<String, Object> latestOnDisk() {
        Path dir = Path.of("backups");
        if (!Files.isDirectory(dir)) {
            return Map.of("found", false);
        }
        try (var stream = Files.list(dir)) {
            Path newest = stream
                    .filter(p -> p.getFileName().toString().startsWith("liteerp-backup-"))
                    .filter(p -> p.getFileName().toString().endsWith(".zip"))
                    .max(Comparator.comparing(p -> p.toFile().lastModified()))
                    .orElse(null);
            if (newest == null) {
                return Map.of("found", false);
            }
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("found", true);
            info.put("fileName", newest.getFileName().toString());
            info.put("sizeBytes", Files.size(newest));
            info.put("modifiedAt", LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(newest.toFile().lastModified()), ZoneId.systemDefault()).toString());
            return info;
        } catch (IOException e) {
            return Map.of("found", false, "error", e.getMessage());
        }
    }

    private Map<String, Object> buildManifest() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("product", "LiteERP");
        m.put("createdAt", LocalDateTime.now().toString());
        m.put("note", "restore: 停服 → 解压 database.zip 覆盖 data 目录 → 启动 → 跑 smoke_test.py");
        Map<String, Object> counts = new LinkedHashMap<>();
        for (String table : COUNTED_TABLES) {
            counts.put(table, count(table));
        }
        m.put("rowCounts", counts);
        m.put("schemaVersion", currentSchemaVersion());
        return m;
    }

    private long count(String table) {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("select count(*) from " + table)) {
            return rs.next() ? rs.getLong(1) : -1L;
        } catch (Exception e) {
            // 表不存在（例如模块被裁掉）不该让整次备份失败
            return -1L;
        }
    }

    private String currentSchemaVersion() {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                     "select version from flyway_schema_history where success = true order by installed_rank desc limit 1")) {
            return rs.next() ? rs.getString(1) : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }

    /** H2 的在线备份：一条 SQL，不会拷到写了一半的文件。 */
    private byte[] h2Backup() throws Exception {
        try {
            return h2BackupVia("BACKUP TO");
        } catch (Exception e) {
            // 内存库（test profile / 内存模式）不支持 BACKUP TO，退成逻辑备份 SCRIPT
            if (String.valueOf(e.getMessage()).contains("not persistent")) {
                log.info("当前 H2 非文件库，改用 SCRIPT 逻辑备份");
                return h2BackupVia("SCRIPT TO");
            }
            throw e;
        }
    }

    private byte[] h2BackupVia(String command) throws Exception {
        Path tmp = Files.createTempFile("liteerp-h2-", ".zip");
        Files.deleteIfExists(tmp);
        String target = tmp.toAbsolutePath().toString().replace('\\', '/');
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute(command + " '" + target + "'");
        }
        byte[] bytes = Files.readAllBytes(tmp);
        Files.deleteIfExists(tmp);
        log.info("H2 在线备份完成 command={} size={}KB", command, bytes.length / 1024);
        return bytes;
    }

    /**
     * MySQL 走外部 mysqldump：JDBC 拼不出一个能直接 source 回去的完整 dump。
     * 简单可靠优先于"看起来很自动"。
     */
    private byte[] mysqlDump(String jdbcUrl) throws Exception {
        String[] parts = jdbcUrl.split("\\?")[0].replace("jdbc:mysql://", "").split("/");
        String hostPort = parts[0];
        String db = parts.length > 1 ? parts[1] : "";
        String host = hostPort.contains(":") ? hostPort.substring(0, hostPort.indexOf(':')) : hostPort;
        String port = hostPort.contains(":") ? hostPort.substring(hostPort.indexOf(':') + 1) : "3306";
        String user = System.getenv().getOrDefault("LITEERP_DB_USER", "root");
        String password = System.getenv().getOrDefault("LITEERP_DB_PASSWORD", "");

        ProcessBuilder pb = new ProcessBuilder("mysqldump", "-h", host, "-P", port, "-u", user,
                "--single-transaction", "--routines", "--triggers", db);
        pb.environment().put("MYSQL_PWD", password);
        pb.redirectErrorStream(false);
        Process p = pb.start();
        byte[] out = p.getInputStream().readAllBytes();
        String err = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) {
            throw new IllegalStateException("mysqldump 执行失败（是否已安装并在 PATH 中？）：" + err.trim());
        }
        return out;
    }

    /** 供恢复脚本核对：包里的 manifest 与当前库是否同一套结构。 */
    public void writeTo(OutputStream out) throws IOException {
        out.write(create().content());
    }
}
