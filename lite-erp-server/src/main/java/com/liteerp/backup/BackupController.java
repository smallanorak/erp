package com.liteerp.backup;

import com.liteerp.common.api.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 备份出口。只给管理员：包里是整库数据，等同账号密码。
 */
@Slf4j
@RestController
@RequestMapping("/api/system/backup")
@RequiredArgsConstructor
public class BackupController {

    private final BackupService backupService;

    /** 最近一次落盘的备份包信息，用于在设置页提示"上次备份是什么时候"。 */
    @GetMapping("/latest")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Map<String, Object>> latest() {
        return Result.ok(backupService.latestOnDisk());
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> download() {
        try {
            BackupService.BackupFile file = backupService.create();
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName() + "\"")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(file.content());
        } catch (Exception e) {
            log.error("备份失败", e);
            // 明确报错，不要给一个"下载成功但内容是错误页"的文件
            return ResponseEntity.internalServerError()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(("{\"code\":500,\"msg\":\"" + e.getMessage().replace("\"", "'") + "\",\"data\":null}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
}
