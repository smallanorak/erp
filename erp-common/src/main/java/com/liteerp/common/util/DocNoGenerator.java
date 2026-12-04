package com.liteerp.common.util;

import com.liteerp.common.context.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 单据号生成器。
 *
 * <p>格式：{前缀}{yyyyMMdd}{5 位流水}，例如 CG2026120400001。
 * 流水按月维度在 sys_seq 表中递增，按租户隔离，通过 UPDATE 行锁保证多实例唯一。</p>
 *
 * <p>不引入 Redis，是刻意的取舍：中小规模下 DB 序列足够，且少一个部署组件。</p>
 */
@Component
@RequiredArgsConstructor
public class DocNoGenerator {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final JdbcTemplate jdbcTemplate;

    public String next(String prefix, Long tenantId) {
        String key = prefix + ":" + LocalDate.now().format(DAY);
        long seq = nextSeq(tenantId, key);
        return prefix + LocalDate.now().format(DAY) + String.format("%05d", seq);
    }

    public String next(String prefix) {
        return next(prefix, TenantContext.getTenantId());
    }

    private long nextSeq(Long tenantId, String seqKey) {
        Long effectiveTenant = tenantId == null ? 0L : tenantId;
        int updated = jdbcTemplate.update(
                "update sys_seq set seq_val = seq_val + 1 where tenant_id = ? and seq_key = ?",
                effectiveTenant, seqKey);
        if (updated == 0) {
            try {
                jdbcTemplate.update(
                        "insert into sys_seq(tenant_id, seq_key, seq_val) values(?, ?, 1)",
                        effectiveTenant, seqKey);
            } catch (DuplicateKeyException ignored) {
                // 并发下别的实例已插入，退回增量更新
                jdbcTemplate.update(
                        "update sys_seq set seq_val = seq_val + 1 where tenant_id = ? and seq_key = ?",
                        effectiveTenant, seqKey);
            }
        }
        Long val = jdbcTemplate.queryForObject(
                "select seq_val from sys_seq where tenant_id = ? and seq_key = ?",
                Long.class, effectiveTenant, seqKey);
        return val == null ? 1L : val;
    }
}