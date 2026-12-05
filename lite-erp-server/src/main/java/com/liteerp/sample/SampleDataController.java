package com.liteerp.sample;

import com.liteerp.common.api.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 首启向导的「导入样例数据」入口。
 *
 * <p>限管理员：样例数据会写主数据和两张已确认单据，
 * 普通操作员不该有权限在账套里凭空造单。</p>
 */
@RestController
@RequestMapping("/api/system/sample")
@RequiredArgsConstructor
public class SampleDataController {

    private final SampleDataService sampleDataService;

    @GetMapping("/status")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Map<String, Object>> status() {
        return Result.ok(sampleDataService.status());
    }

    @PostMapping("/import")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<SampleDataService.SampleResult> importSample() {
        return Result.ok(sampleDataService.importSample());
    }
}
