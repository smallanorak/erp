package com.liteerp.system.controller;

import com.liteerp.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 语言包接口。
 *
 * <p>前端一次性拉取整包（几十条），比逐条请求划算；包很小，
 * 也不值得为它做缓存分层。</p>
 */
@Tag(name = "48-国际化")
@RestController
@RequestMapping("/api/system/i18n")
@RequiredArgsConstructor
public class I18nController {

    private static final List<String> KEYS = List.of(
            "menu.dashboard", "menu.masterdata", "menu.purchase", "menu.sales",
            "menu.inventory", "menu.finance", "menu.system",
            "action.save", "action.cancel", "action.confirm", "action.query",
            "action.export", "action.print", "action.reverse", "action.delete",
            "status.DRAFT", "status.CONFIRMED", "status.REVERSED", "status.CANCELLED", "status.SETTLED",
            "report.salesAmount", "report.grossProfit", "report.grossRate",
            "report.receivable", "report.payable", "report.stockAmount", "report.overdueReceivable");

    private final MessageSource messageSource;

    @Operation(summary = "获取语言包（默认简体中文）")
    @GetMapping
    public Result<Map<String, String>> bundle(
            @RequestParam(defaultValue = "zh_CN") String lang) {
        Locale locale = switch (lang) {
            case "en", "en_US", "en-US" -> Locale.US;
            default -> Locale.SIMPLIFIED_CHINESE;
        };
        Map<String, String> bundle = new LinkedHashMap<>();
        for (String key : KEYS) {
            bundle.put(key, messageSource.getMessage(key, null, key, locale));
        }
        return Result.ok(bundle);
    }
}