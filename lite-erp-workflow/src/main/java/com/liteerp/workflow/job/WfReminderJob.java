package com.liteerp.workflow.job;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.context.TraceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 审批超时提醒：把挂着太久的待办记一次提醒。
 *
 * <p>只做"记账"不做"发消息"：通知渠道（企业微信、飞书、邮件、短信）因租户而异，
 * 现在硬接一种渠道，换一家客户就要改代码。这里累加 remind_count、写 last_remind_at，
 * 待办列表据此显示"已超时 N 小时 / 已提醒 M 次"；接渠道时在 {@link #remindTenant} 里
 * 拿到这批任务再发即可，不用动表和查询。</p>
 *
 * <p>两个时间参数：超过 {@code overdue-hours} 才算超时；两条提醒之间至少隔
 * {@code remind-interval-hours}，避免一天刷十几次。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WfReminderJob {

    private final JdbcTemplate jdbcTemplate;

    @Value("${liteerp.workflow.overdue-hours:24}")
    private long overdueHours = 24;

    @Value("${liteerp.workflow.remind-interval-hours:24}")
    private long remindIntervalHours = 24;

    @Scheduled(cron = "${liteerp.workflow.remind-cron:0 0 9,15 * * *}")
    public void run() {
        // 定时任务没有请求上下文，自己造一个可 grep 的 traceId：job-wf-<8位>
        String jobTraceId = "job-wf-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        TraceContext.set(jobTraceId);
        try {
            scan();
        } finally {
            TraceContext.clear();
        }
    }

    private void scan() {
        if (overdueHours <= 0) {
            return;
        }
        List<Long> tenants = jdbcTemplate.queryForList("""
                select distinct tenant_id from wf_task
                 where deleted = 0 and status = 'PENDING'
                """, Long.class);
        if (tenants.isEmpty()) {
            return;
        }
        int total = 0;
        for (Long tenantId : tenants) {
            TenantContext.set(tenantId, null, "system");
            try {
                total += remindTenant(tenantId);
            } catch (Exception e) {
                // 一个账套失败不影响其他账套，也不重试：失败原因记日志，下一次调度再看
                log.warn("账套 {} 审批超时提醒失败：{}", tenantId, e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
        if (total > 0) {
            log.info("审批超时提醒完成，共 {} 条待办", total);
        }
    }

    private int remindTenant(Long tenantId) {
        LocalDateTime now = LocalDateTime.now();
        int updated = jdbcTemplate.update("""
                        update wf_task
                           set remind_count = coalesce(remind_count, 0) + 1,
                               last_remind_at = ?,
                               updated_at = ?
                         where tenant_id = ?
                           and deleted = 0
                           and status = 'PENDING'
                           and created_at <= ?
                           and (last_remind_at is null or last_remind_at <= ?)
                           and exists (select 1 from wf_instance i
                                        where i.id = wf_task.instance_id
                                          and i.deleted = 0
                                          and i.status = 'RUNNING')
                        """,
                now, now, tenantId,
                now.minusHours(overdueHours), now.minusHours(remindIntervalHours));
        if (updated > 0) {
            log.info("账套 {} 有 {} 条待办超时 {} 小时以上，已记录提醒", tenantId, updated, overdueHours);
        }
        return updated;
    }
}