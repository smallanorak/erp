package com.liteerp.finance.service;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.SqlMaps;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户/供应商对账单。
 *
 * <p>这是往来账模块最常被要求的一样东西：月底会计把对账单发给对方，"你欠我多少、
 * 这期间发生了什么"一目了然。以前只能导出台账在 Excel 里手工拼，现在直接出。</p>
 *
 * <p>口径：期初 = 截止 start 前一天仍未结的余额；本期 = start~end 新发生的账；
 * 期末 = 期初 + 本期发生 - 本期收款。三个数必须能对上，对不上就是账有问题。</p>
 */
@Service
@RequiredArgsConstructor
public class StatementService {

    private final JdbcTemplate jdbcTemplate;

    public Map<String, Object> statement(String type, Long partnerId, String startDate, String endDate) {
        if (!"AR".equals(type) && !"AP".equals(type)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "对账类型只能是 AR 或 AP");
        }
        LocalDate start = StringUtils.hasText(startDate)
                ? LocalDate.parse(startDate) : LocalDate.now().withDayOfMonth(1);
        LocalDate end = StringUtils.hasText(endDate) ? LocalDate.parse(endDate) : LocalDate.now();
        Long tenantId = TenantContext.getTenantId();

        String partnerName = jdbcTemplate.query("""
                select partner_name from fin_ar_ap
                where tenant_id = ? and type = ? and partner_id = ? and deleted = 0
                order by id desc limit 1
                """, rs -> rs.next() ? rs.getString(1) : null, tenantId, type, partnerId);
        if (partnerName == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "该往来单位没有台账记录");
        }

        BigDecimal opening = scalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where tenant_id = ? and type = ? and partner_id = ? and deleted = 0
                  and status <> 'REVERSED' and biz_date < ?
                """, tenantId, type, partnerId, start);

        List<Map<String, Object>> items = SqlMaps.rows(jdbcTemplate.queryForList("""
                select doc_no as doc_no, biz_date as biz_date, source_type as source_type,
                       source_no as source_no, amount, settled_amount as settled_amount,
                       balance, status, due_date as due_date
                from fin_ar_ap
                where tenant_id = ? and type = ? and partner_id = ? and deleted = 0
                  and biz_date between ? and ?
                order by biz_date, id
                """, tenantId, type, partnerId, start, end));

        List<Map<String, Object>> settlements = SqlMaps.rows(jdbcTemplate.queryForList("""
                select s.doc_no as doc_no, s.settle_date as biz_date, s.amount as amount,
                       s.method, s.remark
                from fin_settlement s
                where s.tenant_id = ? and s.type = ? and s.partner_id = ? and s.deleted = 0
                  and s.status = 'CONFIRMED'
                  and s.settle_date between ? and ?
                order by s.settle_date, s.id
                """, tenantId, type, partnerId, start, end));

        BigDecimal periodAmount = BigDecimal.ZERO;
        for (Map<String, Object> item : items) {
            Object amount = item.get("amount");
            if (amount instanceof BigDecimal bd && !"REVERSED".equals(item.get("status"))) {
                periodAmount = periodAmount.add(bd);
            }
        }
        BigDecimal periodSettled = BigDecimal.ZERO;
        for (Map<String, Object> s : settlements) {
            Object amount = s.get("amount");
            if (amount instanceof BigDecimal bd) {
                periodSettled = periodSettled.add(bd);
            }
        }
        BigDecimal closing = opening.add(periodAmount).subtract(periodSettled);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        result.put("partnerId", partnerId);
        result.put("partnerName", partnerName);
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());
        result.put("openingBalance", opening);
        result.put("periodAmount", periodAmount);
        result.put("periodSettled", periodSettled);
        result.put("closingBalance", closing);
        result.put("items", items);
        result.put("settlements", settlements);
        return result;
    }

    private BigDecimal scalar(String sql, Object... args) {
        BigDecimal value = jdbcTemplate.queryForObject(sql, BigDecimal.class, args);
        return value == null ? BigDecimal.ZERO : value;
    }
}