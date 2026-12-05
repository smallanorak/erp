package com.liteerp.digest;

import com.liteerp.common.api.Result;
import com.liteerp.framework.audit.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 经营日报：预览与发送测试。
 *
 * <p>只提供"预览 + 立刻发一条"，定时推送由 {@link DigestJob} 负责。
 * 先预览再发，能避免把写错的 webhook 发到客户群里。</p>
 */
@Tag(name = "46-经营日报")
@RestController
@RequestMapping("/api/system/digest")
@RequiredArgsConstructor
public class DigestController {

    private final DigestService digestService;

    @Operation(summary = "预览昨日日报")
    @GetMapping("/preview")
    public Result<Map<String, Object>> preview() {
        return Result.ok(digestService.preview());
    }

    @Operation(summary = "立即发送一条测试日报")
    @PostMapping("/test")
    @PreAuthorize("hasAuthority('sys:setting')")
    @AuditLog(module = "系统", action = "发送经营日报测试")
    public Result<Map<String, Object>> test() {
        return Result.ok(digestService.sendTest());
    }
}