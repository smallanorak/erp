package com.liteerp.system.controller;

import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.api.Result;
import com.liteerp.framework.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 审计日志查询。
 *
 * <p>审计表 {@code sys_audit_log} 由切面用原生 SQL 直插，不走 MyBatis-Plus，
 * 这里也手写 SQL 并显式带 {@code tenant_id}，不依赖租户插件对原生 SQL 的注入。</p>
 *
 * <p>只做只读分页：审计记录不可改、不可删，这是它和普通业务表的本质区别。</p>
 */
@Tag(name = "04-审计日志")
@RestController
@RequestMapping("/api/system/audit")
@RequiredArgsConstructor
public class AuditController {

    private final JdbcTemplate jdbcTemplate;

    @Operation(summary = "审计日志分页（按时间倒序）")
    @GetMapping
    @PreAuthorize("hasAuthority('sys:audit')")
    public Result<PageResult<AuditLogVO>> page(PageQuery query,
                                                @RequestParam(required = false) String success) {
        Long tenantId = SecurityUtils.currentTenantId();

        StringBuilder where = new StringBuilder(" where tenant_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (StringUtils.hasText(query.getKeyword())) {
            where.append(" and (username like ? or module like ? or action like ? or target like ?)");
            String kw = "%" + query.getKeyword().trim() + "%";
            for (int i = 0; i < 4; i++) {
                args.add(kw);
            }
        }
        if (StringUtils.hasText(success)) {
            where.append(" and success = ?");
            args.add(("true".equals(success) || "1".equals(success)) ? 1 : 0);
        }

        Long total = jdbcTemplate.queryForObject(
                "select count(1) from sys_audit_log" + where, Long.class, args.toArray());

        long offset = (query.getPage() - 1) * query.getSize();
        // 文本块与动态条件拼接时行尾没有空格，必须显式补，否则会拼出 created_atfrom / ?order by
        String sql = "select id, username, module, action, target, request_uri, request_ip,"
                + " success, error_msg, cost_ms, created_at"
                + " from sys_audit_log"
                + where
                // created_at 是可空列（V1 建表如此），历史数据或人工补录可能留下空值。
                // 只按 created_at 排序时，同秒内的多条记录顺序不稳定，补 id 兜底。
                + " order by created_at desc, id desc limit ?, ?";
        List<AuditLogVO> records = jdbcTemplate.query(
                sql,
                (rs, i) -> {
                    // 直接 toLocalDateTime() 遇到空值会抛 NPE，整页变成「系统繁忙」，这里必须兜住
                    java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
                    return new AuditLogVO(
                            rs.getLong("id"),
                            rs.getString("username"),
                            rs.getString("module"),
                            rs.getString("action"),
                            rs.getString("target"),
                            rs.getString("request_uri"),
                            rs.getString("request_ip"),
                            rs.getInt("success"),
                            rs.getString("error_msg"),
                            rs.getLong("cost_ms"),
                            createdAt == null ? null : createdAt.toLocalDateTime());
                },
                appendLimitArgs(args, offset, query.getSize()));

        PageResult<AuditLogVO> result = new PageResult<>();
        result.setTotal(total == null ? 0 : total);
        result.setPage(query.getPage());
        result.setSize(query.getSize());
        result.setRecords(records);
        return Result.ok(result);
    }

    private Object[] appendLimitArgs(List<Object> args, long offset, long size) {
        List<Object> all = new ArrayList<>(args);
        all.add(offset);
        all.add(size);
        return all.toArray();
    }

    /** 审计日志只读视图 */
    public record AuditLogVO(Long id, String username, String module, String action, String target,
                             String requestUri, String requestIp, Integer success, String errorMsg,
                             Long costMs, LocalDateTime createdAt) {
    }
}
