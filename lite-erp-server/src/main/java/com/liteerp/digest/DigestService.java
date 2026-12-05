package com.liteerp.digest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.finance.service.ReportService;
import com.liteerp.inventory.service.InventoryService;
import com.liteerp.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 经营日报：把前一日的经营数字拼成一段可读文本，推到企业微信 / 钉钉 / 飞书群。
 *
 * <p>为什么是文本而不是图片或网页：群里只需要一眼看完"昨天卖了多少、赚了多少、欠多少"，
 * 图片要打开、网页要登录，文本可以直接在手机上读完。</p>
 *
 * <p>推送渠道按 webhook 域名自动识别，也允许显式指定；识别不出来时按通用 JSON
 * {@code {"text": "..."}} 发送，接自建网关时不用改代码。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DigestService {

    public static final String ENABLED_KEY = SysSettingService.DIGEST_ENABLED;
    public static final String WEBHOOK_KEY = SysSettingService.DIGEST_WEBHOOK;
    public static final String CHANNEL_KEY = SysSettingService.DIGEST_CHANNEL;

    /** 渠道：auto 表示按 webhook 域名判断。 */
    public static final String CHANNEL_AUTO = "auto";
    public static final String CHANNEL_WECOM = "wecom";
    public static final String CHANNEL_DINGTALK = "dingtalk";
    public static final String CHANNEL_FEISHU = "feishu";
    public static final String CHANNEL_GENERIC = "generic";

    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.00");
    private static final DecimalFormat RATE = new DecimalFormat("0.00");

    private final ReportService reportService;
    private final InventoryService inventoryService;
    private final SysSettingService settingService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    /** 预览：默认取昨天，返回标题、正文与是否已配置 webhook。 */
    public Map<String, Object> preview() {
        LocalDate day = LocalDate.now().minusDays(1);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", day.toString());
        result.put("tenantName", tenantName());
        result.put("enabled", "true".equalsIgnoreCase(settingService.get(ENABLED_KEY, "false")));
        result.put("webhookConfigured", StringUtils.hasText(settingService.get(WEBHOOK_KEY, "")));
        result.put("channel", resolveChannel(settingService.get(CHANNEL_KEY, CHANNEL_AUTO),
                settingService.get(WEBHOOK_KEY, "")));
        result.put("content", render(day));
        return result;
    }

    /** 立即发送一条测试日报，返回实际投递的渠道与正文。 */
    public Map<String, Object> sendTest() {
        String webhook = settingService.get(WEBHOOK_KEY, "");
        if (!StringUtils.hasText(webhook)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "未配置 webhook 地址，请先填写并保存");
        }
        String channel = resolveChannel(settingService.get(CHANNEL_KEY, CHANNEL_AUTO), webhook);
        String content = render(LocalDate.now().minusDays(1));
        send(webhook, channel, content);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channel", channel);
        result.put("content", content);
        return result;
    }

    /** 生成日报正文。日期为被统计的那一天（通常是昨天）。 */
    public String render(LocalDate day) {
        Map<String, Object> overview = reportService.overview(day.toString(), day.toString());
        StringBuilder sb = new StringBuilder(512);
        sb.append("## 经营日报 · ").append(day).append('\n');
        sb.append("账套：").append(tenantName()).append("\n\n");
        sb.append("> 销售出库 ").append(money(overview.get("salesAmount"))).append(" 元 / ")
                .append(intOf(overview.get("salesDocCount"))).append(" 单，退货 ")
                .append(money(overview.get("returnAmount"))).append(" 元\n\n");
        sb.append("> 毛利 ").append(money(overview.get("grossProfit"))).append(" 元，毛利率 ")
                .append(rate(overview.get("grossRate"))).append("%\n\n");
        sb.append("> 采购入库 ").append(money(overview.get("purchaseAmount"))).append(" 元 / ")
                .append(intOf(overview.get("purchaseDocCount"))).append(" 单\n\n");
        sb.append("> 应收余额 ").append(money(overview.get("receivable"))).append(" 元，其中逾期 ")
                .append(money(overview.get("overdueReceivable"))).append(" 元\n\n");
        sb.append("> 应付余额 ").append(money(overview.get("payable"))).append(" 元，库存结存 ")
                .append(money(overview.get("stockAmount"))).append(" 元\n\n");

        List<Map<String, Object>> overdue = overdueReceivables();
        sb.append("### 今日待办\n\n");
        if (overdue.isEmpty()) {
            sb.append("- 逾期应收：无\n");
        } else {
            sb.append("- 逾期应收（未结余额最大的 ").append(overdue.size()).append(" 笔）\n");
            for (Map<String, Object> row : overdue) {
                sb.append("  - ").append(row.get("partnerName")).append(' ')
                        .append(money(row.get("balance"))).append(" 元，逾期 ")
                        .append(row.get("overdueDays")).append(" 天\n");
            }
        }

        List<Map<String, Object>> expiring = expiringBatches();
        if (expiring.isEmpty()) {
            sb.append("- 临期批次：30 天内无\n\n");
        } else {
            sb.append("- 临期批次（30 天内到期）\n");
            for (Map<String, Object> row : expiring) {
                Object days = row.get("shelfDays");
                sb.append("  - ").append(row.get("materialName")).append(" 批次 ")
                        .append(row.get("batchNo") == null ? "-" : row.get("batchNo"))
                        .append('，')
                        .append(days == null ? "无保质期" : (intOf(days) < 0 ? "已过期" : "剩 " + days + " 天"))
                        .append('\n');
            }
            sb.append('\n');
        }

        sb.append("数据口径：按业务日期统计，仅含已确认单据；毛利 = 销售额 - 出库成本，");
        sb.append("按移动平均成本计价。");
        return sb.toString();
    }

    /** 逾期应收 Top3：余额降序，按月结习惯先催大的。 */
    private List<Map<String, Object>> overdueReceivables() {
        Long tenantId = com.liteerp.common.context.TenantContext.getTenantId();
        if (tenantId == null) {
            return List.of();
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                select partner_name, balance, due_date
                from fin_ar_ap
                where tenant_id = ? and type = 'AR' and deleted = 0
                  and status not in ('SETTLED','REVERSED')
                  and due_date < ?
                  and balance > 0
                order by balance desc
                limit 3
                """, tenantId, LocalDate.now());
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("partnerName", row.get("partner_name"));
            item.put("balance", row.get("balance"));
            Object due = row.get("due_date");
            long overdueDays = 0;
            if (due instanceof java.sql.Date date) {
                overdueDays = java.time.temporal.ChronoUnit.DAYS.between(date.toLocalDate(), LocalDate.now());
            } else if (due instanceof LocalDate date) {
                overdueDays = java.time.temporal.ChronoUnit.DAYS.between(date, LocalDate.now());
            }
            item.put("overdueDays", overdueDays);
            result.add(item);
        }
        return result;
    }

    /** 30 天内临期（含已过期）批次 Top3，按剩余天数升序。 */
    private List<Map<String, Object>> expiringBatches() {
        List<Map<String, Object>> rows = inventoryService.expiringBatches(30);
        return rows.size() <= 3 ? rows : rows.subList(0, 3);
    }

    /** 按渠道拼装请求体并发送；HTTP 非 2xx 或平台返回 errcode 非 0 都算失败。 */
    public void send(String webhook, String channel, String content) {
        try {
            Map<String, Object> payload = switch (channel) {
                case CHANNEL_WECOM -> Map.of("msgtype", "markdown", "markdown", Map.of("content", content));
                case CHANNEL_DINGTALK -> Map.of("msgtype", "markdown",
                        "markdown", Map.of("title", "经营日报", "text", content));
                case CHANNEL_FEISHU -> Map.of("msg_type", "text", "content", Map.of("text", content));
                default -> Map.of("text", content);
            };
            String body = objectMapper.writeValueAsString(payload);
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(webhook))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            String resp = response.body() == null ? "" : response.body();
            if (response.statusCode() / 100 != 2) {
                throw new BizException(ErrorCode.PARAM_ERROR,
                        "webhook 返回 HTTP " + response.statusCode() + "：" + trim(resp));
            }
            int errcode = errcodeOf(resp);
            if (errcode != 0) {
                throw new BizException(ErrorCode.PARAM_ERROR, "webhook 返回错误 " + errcode + "：" + trim(resp));
            }
            log.info("经营日报已推送，渠道 {}，长度 {}", channel, content.length());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_ERROR, "推送失败：" + e.getMessage());
        }
    }

    /** webhook 里带 errcode / code 的平台（企业微信、钉钉、飞书）要二次判错。 */
    private int errcodeOf(String body) {
        if (!StringUtils.hasText(body) || body.indexOf("err") < 0 && body.indexOf("code") < 0) {
            return 0;
        }
        try {
            Map<?, ?> map = objectMapper.readValue(body, Map.class);
            Object errcode = map.get("errcode") != null ? map.get("errcode") : map.get("code");
            if (errcode instanceof Number number) {
                return number.intValue();
            }
        } catch (Exception ignored) {
            // 非 JSON 响应（自建网关返回纯文本）不判错，HTTP 2xx 即视为成功
        }
        return 0;
    }

    public String resolveChannel(String configured, String webhook) {
        if (StringUtils.hasText(configured) && !CHANNEL_AUTO.equalsIgnoreCase(configured)) {
            return configured.toLowerCase();
        }
        String url = webhook == null ? "" : webhook.toLowerCase();
        if (url.contains("qyapi.weixin.qq.com")) {
            return CHANNEL_WECOM;
        }
        if (url.contains("oapi.dingtalk.com")) {
            return CHANNEL_DINGTALK;
        }
        if (url.contains("open.feishu.cn") || url.contains("open.larksuite.com")) {
            return CHANNEL_FEISHU;
        }
        return CHANNEL_GENERIC;
    }

    private String tenantName() {
        Long tenantId = com.liteerp.common.context.TenantContext.getTenantId();
        if (tenantId == null) {
            return "-";
        }
        List<String> names = jdbcTemplate.queryForList(
                "select name from sys_tenant where id = ?", String.class, tenantId);
        return names.isEmpty() ? "-" : names.get(0);
    }

    private String money(Object value) {
        return MONEY.format(value instanceof Number number ? number : BigDecimal.ZERO);
    }

    private String rate(Object value) {
        return RATE.format(value instanceof Number number ? number : BigDecimal.ZERO);
    }

    private int intOf(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private String trim(String text) {
        return text.length() > 200 ? text.substring(0, 200) + "..." : text;
    }
}
