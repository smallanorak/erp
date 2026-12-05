package com.liteerp.finance.service;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.util.SqlMaps;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 经营报表。
 *
 * <p>这里回答的是老板真正会问的四句话：这个月赚了多少、钱压在哪、哪个客户最肥、
 * 这东西进价涨了没有。所以报表只有四张，不做"万能报表设计器"——
 * 中小企业要的是几个确定的数字，不是一套 BI 工具。</p>
 *
 * <p>全部用 JdbcTemplate 手写 SQL 并显式带 tenant_id：多表 join 时租户插件会重复注入条件，
 * 手写反而更可控，也免得报表数字因为拦截器行为变化而漂移。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final JdbcTemplate jdbcTemplate;

    private Long tenant() {
        Long id = TenantContext.getTenantId();
        return id == null ? 0L : id;
    }

    /**
     * 老板看板：一屏看完"赚了多少、欠多少、压多少"。
     */
    public Map<String, Object> overview(String startDate, String endDate) {
        LocalDate start = StringUtils.hasText(startDate)
                ? LocalDate.parse(startDate) : LocalDate.now().withDayOfMonth(1);
        LocalDate end = StringUtils.hasText(endDate) ? LocalDate.parse(endDate) : LocalDate.now();
        Long tenantId = tenant();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("startDate", start.toString());
        result.put("endDate", end.toString());

        Map<String, Object> sales = normalizeRow(jdbcTemplate.queryForMap("""
                select coalesce(sum(total_amount),0) as amount,
                       coalesce(sum(cost_amount),0) as cost,
                       count(1) as doc_count
                from sal_shipment
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and shipment_date between ? and ?
                """, tenantId, start, end));
        Map<String, Object> returns = normalizeRow(jdbcTemplate.queryForMap("""
                select coalesce(sum(total_amount),0) as amount,
                       coalesce(sum(cost_amount),0) as cost
                from sal_return
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and return_date between ? and ?
                """, tenantId, start, end));
        Map<String, Object> purchase = normalizeRow(jdbcTemplate.queryForMap("""
                select coalesce(sum(total_amount),0) as amount, count(1) as doc_count
                from pur_receipt
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and receipt_date between ? and ?
                """, tenantId, start, end));

        BigDecimal salesAmount = dec(sales.get("amount")).subtract(dec(returns.get("amount")));
        BigDecimal salesCost = dec(sales.get("cost")).subtract(dec(returns.get("cost")));
        BigDecimal gross = salesAmount.subtract(salesCost);
        BigDecimal grossRate = salesAmount.signum() == 0 ? BigDecimal.ZERO
                : gross.divide(salesAmount, 4, RoundingMode.HALF_UP).multiply(new BigDecimal("100"))
                .setScale(2, RoundingMode.HALF_UP);

        result.put("salesAmount", salesAmount);
        result.put("salesCost", salesCost);
        result.put("grossProfit", gross);
        result.put("grossRate", grossRate);
        result.put("salesDocCount", sales.get("docCount"));
        result.put("returnAmount", dec(returns.get("amount")));
        result.put("purchaseAmount", dec(purchase.get("amount")));
        result.put("purchaseDocCount", purchase.get("docCount"));

        result.put("receivable", scalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where tenant_id = ? and type = 'AR' and status not in ('SETTLED','REVERSED') and deleted = 0
                """, tenantId));
        result.put("payable", scalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where tenant_id = ? and type = 'AP' and status not in ('SETTLED','REVERSED') and deleted = 0
                """, tenantId));
        result.put("stockAmount", scalar("""
                select coalesce(sum(qty * avg_cost),0) from inv_stock where tenant_id = ? and deleted = 0
                """, tenantId));
        result.put("overdueReceivable", scalar("""
                select coalesce(sum(balance),0) from fin_ar_ap
                where tenant_id = ? and type = 'AR' and status not in ('SETTLED','REVERSED')
                  and deleted = 0 and due_date < ?
                """, tenantId, LocalDate.now()));

        // 本月毛利走势（按日），够画一条折线
        result.put("dailyTrend", normalizeRows(jdbcTemplate.queryForList("""
                select shipment_date as biz_date,
                       sum(total_amount) as amount,
                       sum(total_amount - cost_amount) as gross
                from sal_shipment
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and shipment_date between ? and ?
                group by shipment_date order by shipment_date
                """, tenantId, start, end)));
        return result;
    }

    /**
     * 销售毛利明细：按客户或按物料。
     *
     * @param groupBy customer / material
     */
    public List<Map<String, Object>> grossProfit(String groupBy, String startDate, String endDate) {
        LocalDate start = StringUtils.hasText(startDate)
                ? LocalDate.parse(startDate) : LocalDate.now().withDayOfMonth(1);
        LocalDate end = StringUtils.hasText(endDate) ? LocalDate.parse(endDate) : LocalDate.now();
        boolean byMaterial = "material".equalsIgnoreCase(groupBy);

        String sql = byMaterial ? """
                select i.material_code as code, i.material_name as name,
                       sum(i.qty) as qty,
                       sum(i.amount) as sales_amount,
                       sum(i.cost_amount) as cost_amount,
                       sum(i.amount - i.cost_amount) as gross_profit
                from sal_shipment_item i
                join sal_shipment s on s.id = i.shipment_id and s.tenant_id = i.tenant_id and s.deleted = 0
                where i.tenant_id = ? and s.status = 'CONFIRMED' and i.deleted = 0
                  and s.shipment_date between ? and ?
                group by i.material_code, i.material_name
                order by gross_profit desc
                """ : """
                select s.customer_name as name,
                       count(distinct s.id) as doc_count,
                       sum(s.total_amount) as sales_amount,
                       sum(s.cost_amount) as cost_amount,
                       sum(s.total_amount - s.cost_amount) as gross_profit
                from sal_shipment s
                where s.tenant_id = ? and s.status = 'CONFIRMED' and s.deleted = 0
                  and s.shipment_date between ? and ?
                group by s.customer_name
                order by gross_profit desc
                """;
        List<Map<String, Object>> rows = normalizeRows(new ArrayList<>(jdbcTemplate.queryForList(
                sql, tenant(), start, end)));
        for (Map<String, Object> row : rows) {
            BigDecimal amount = dec(row.get("salesAmount"));
            BigDecimal gross = dec(row.get("grossProfit"));
            row.put("grossRate", amount.signum() == 0 ? BigDecimal.ZERO
                    : gross.divide(amount, 4, RoundingMode.HALF_UP).multiply(new BigDecimal("100"))
                    .setScale(2, RoundingMode.HALF_UP));
        }
        return rows;
    }

    /**
     * 库存周转：出库成本 / 平均库存金额，按物料。
     *
     * <p>平均库存用"期初 + 期末 / 2"的简化口径——中小企业没有月度快照表，
     * 精确加权平均周转率需要每日库存快照，投入产出不划算。口径写在接口返回里，不藏着。</p>
     */
    public List<Map<String, Object>> inventoryTurnover(String startDate, String endDate) {
        LocalDate start = StringUtils.hasText(startDate)
                ? LocalDate.parse(startDate).withDayOfMonth(1) : LocalDate.now().withDayOfMonth(1);
        LocalDate end = StringUtils.hasText(endDate) ? LocalDate.parse(endDate) : LocalDate.now();
        List<Map<String, Object>> rows = normalizeRows(new ArrayList<>(jdbcTemplate.queryForList("""
                select m.code as code, m.name as name,
                       coalesce((select sum(case when t.direction < 0 then t.qty else 0 end)
                                 from inv_txn t
                                 where t.tenant_id = m.tenant_id and t.material_id = m.id and t.deleted = 0
                                   and t.created_at between ? and ?), 0) as out_qty,
                       coalesce((select sum(case when t.direction < 0 then t.amount else 0 end)
                                 from inv_txn t
                                 where t.tenant_id = m.tenant_id and t.material_id = m.id and t.deleted = 0
                                   and t.created_at between ? and ?), 0) as out_cost,
                       coalesce((select sum(s.qty) from inv_stock s
                                 where s.tenant_id = m.tenant_id and s.material_id = m.id and s.deleted = 0), 0) as stock_qty,
                       coalesce((select sum(s.qty * s.avg_cost) from inv_stock s
                                 where s.tenant_id = m.tenant_id and s.material_id = m.id and s.deleted = 0), 0) as stock_amount
                from md_material m
                where m.tenant_id = ? and m.deleted = 0 and m.status = 1
                order by out_cost desc
                """, start.atStartOfDay(), end.plusDays(1).atStartOfDay(),
                start.atStartOfDay(), end.plusDays(1).atStartOfDay(), tenant())));
        for (Map<String, Object> row : rows) {
            BigDecimal stockAmount = dec(row.get("stockAmount"));
            BigDecimal outCost = dec(row.get("outCost"));
            // 周转天数 = 期末库存金额 / 日均出库成本；没有出库则视为积压
            BigDecimal dailyCost = outCost.divide(
                    new BigDecimal(Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1)), 4,
                    RoundingMode.HALF_UP);
            row.put("turnoverDays", dailyCost.signum() == 0 ? null
                    : stockAmount.divide(dailyCost, 1, RoundingMode.HALF_UP));
            row.put("idle", outCost.signum() == 0 && stockAmount.signum() > 0);
        }
        return rows;
    }

    /**
     * 采购价格趋势：某物料按月均价。
     */
    public List<Map<String, Object>> priceTrend(Long materialId, String startDate, String endDate) {
        LocalDate start = StringUtils.hasText(startDate)
                ? LocalDate.parse(startDate).minusMonths(11).withDayOfMonth(1)
                : LocalDate.now().minusMonths(11).withDayOfMonth(1);
        LocalDate end = StringUtils.hasText(endDate) ? LocalDate.parse(endDate) : LocalDate.now();
        StringBuilder sql = new StringBuilder("""
                select i.material_code as code, i.material_name as name,
                       concat(year(r.receipt_date), '-', lpad(month(r.receipt_date), 2, '0')) as biz_month,
                       sum(i.qty) as qty,
                       sum(i.amount) as amount,
                       sum(i.amount) / sum(i.qty) as avg_price,
                       min(i.price) as min_price,
                       max(i.price) as max_price
                from pur_receipt_item i
                join pur_receipt r on r.id = i.receipt_id and r.tenant_id = i.tenant_id and r.deleted = 0
                where i.tenant_id = ? and r.status = 'CONFIRMED' and i.deleted = 0
                  and r.receipt_date between ? and ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(tenant());
        args.add(start);
        args.add(end);
        if (materialId != null) {
            sql.append(" and i.material_id = ? ");
            args.add(materialId);
        }
        sql.append("""
                 group by i.material_code, i.material_name, year(r.receipt_date), month(r.receipt_date)
                 order by i.material_code, year(r.receipt_date), month(r.receipt_date)
                """);
        return normalizeRows(jdbcTemplate.queryForList(sql.toString(), args.toArray()));
    }

    private BigDecimal scalar(String sql, Object... args) {
        BigDecimal value = jdbcTemplate.queryForObject(sql, BigDecimal.class, args);
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 把 JDBC 返回的列名统一成 camelCase。
     *
     * <p>同一句 SQL 在 H2 上列标签会变成全小写（sales_amount 还好，salesAmount 就变成 salesamount），
     * 在 MySQL 上则保留书写形式。前端只能认一种写法，所以在这里收口——
     * SQL 别名一律写 snake_case，出口统一转 camelCase，换数据库不用改前端。</p>
     */
    private Map<String, Object> normalizeRow(Map<String, Object> row) {
        return SqlMaps.row(row);
    }

    private List<Map<String, Object>> normalizeRows(List<Map<String, Object>> rows) {
        return SqlMaps.rows(rows);
    }

    private BigDecimal dec(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal bd ? bd : new BigDecimal(value.toString());
    }
}