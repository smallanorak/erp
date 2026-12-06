package com.liteerp.digest;

import com.liteerp.common.context.TraceContext;
import com.liteerp.common.context.TenantContext;
import com.liteerp.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 每天固定时间给配了 webhook 的账套推一条前一日经营日报。
 *
 * <p>定时任务没有登录上下文，租户要自己遍历并显式写入 {@link TenantContext}，
 * 否则读写配置与报表都会落到租户 0 上——这类问题在单租户环境里永远暴露不出来。</p>
 *
 * <p>一个租户推失败不影响其他租户；失败只记日志，不重试，避免凌晨刷屏把群打爆。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DigestJob {

    private final DigestService digestService;
    private final SysSettingService settingService;
    private final JdbcTemplate jdbcTemplate;

    @Scheduled(cron = "${liteerp.digest.cron:0 0 9 * * *}")
    public void runDaily() {
        // 定时任务没有请求，自己造一个可 grep 的号：job-digest-<8位>。
        // 不造的话这一批日志在 [main] 线程里完全没有 traceId，出问题只能按时间翻
        String jobTraceId = "job-digest-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        TraceContext.set(jobTraceId);
        try {
            doRunDaily();
        } finally {
            TraceContext.clear();
        }
    }

    private void doRunDaily() {
        List<Long> tenants = jdbcTemplate.queryForList(
                "select distinct tenant_id from sys_setting"
                        + " where setting_key = ? and lower(setting_value) = 'true' and deleted = 0",
                Long.class, DigestService.ENABLED_KEY);
        if (tenants.isEmpty()) {
            log.debug("没有账套开启经营日报，跳过");
            return;
        }
        LocalDate day = LocalDate.now().minusDays(1);
        for (Long tenantId : tenants) {
            TenantContext.set(tenantId, null, "system");
            try {
                String webhook = settingService.get(DigestService.WEBHOOK_KEY, "");
                if (!StringUtils.hasText(webhook)) {
                    log.warn("账套 {} 开启了经营日报但没配 webhook，跳过", tenantId);
                    continue;
                }
                String channel = digestService.resolveChannel(
                        settingService.get(DigestService.CHANNEL_KEY, DigestService.CHANNEL_AUTO), webhook);
                digestService.send(webhook, channel, digestService.render(day));
                log.info("账套 {} 经营日报已推送（{}）", tenantId, channel);
            } catch (Exception e) {
                log.warn("账套 {} 经营日报推送失败：{}", tenantId, e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
    }
}