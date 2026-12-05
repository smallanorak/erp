package com.liteerp.backup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 备份包必须"能被解开、能读出行数、里面有库文件"。
 * 只断言"没抛异常"是不够的——恢复脚本依赖的正是这些结构。
 */
@SpringBootTest
@ActiveProfiles("test")
class BackupServiceTest {

    @Autowired
    private BackupService backupService;

    @Test
    @DisplayName("备份包包含 manifest 与库文件，manifest 能解析出行数快照")
    void backupProducesRestorableArchive() throws Exception {
        BackupService.BackupFile file = backupService.create();

        assertThat(file.fileName()).startsWith("liteerp-backup-").endsWith(".zip");
        assertThat(file.content().length).isGreaterThan(1024);

        boolean hasManifest = false;
        boolean hasDatabase = false;
        String manifest = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file.content()))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("manifest.json".equals(entry.getName())) {
                    hasManifest = true;
                    manifest = new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                } else if ("database.zip".equals(entry.getName()) || "database.sql".equals(entry.getName())) {
                    hasDatabase = true;
                    assertThat(zip.readAllBytes().length).isGreaterThan(1024);
                }
            }
        }

        assertThat(hasManifest).isTrue();
        assertThat(hasDatabase).isTrue();
        assertThat(manifest).contains("schemaVersion").contains("rowCounts").contains("sys_user");
    }
}