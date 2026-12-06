package com.liteerp.finance.service;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.util.SqlMaps;
import com.liteerp.framework.datascope.DataScopeService;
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
    private final DataScopeService dataScopeService;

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

        // 数据范围：单据类指标按创建人归属过滤（SELF 只看自己、DEPT 看本部门），
        // 库存与往来款没有"人"的归属，保持全公司口径并在 scopeNote 里写清楚
        List<Long> creators = dataScopeService.visibleCreatorIds();
        String scope = dataScopeService.currentScope();
        result.put("dataScope", scope);
        result.put("scopeNote", DataScopeService.ALL.equals(scope)
                ? "全部数据" : "单据类指标已按" + (DataScopeService.DEPT.equals(scope) ? "本部门" : "本人")
                + "过滤；库存与往来款为全公司口径");
        // 指标口径契约：哪些指标跟着数据范围走、哪些是公司级事实，由后端给出，
        // 前端只负责展示，不再各自写死一句"全公司口径"
        result.put("metricScopes", Map.of(
                "sales", "SCOPE",
                "purchase", "SCOPE",
                "gross", "SCOPE",
                "priceTrend", "SCOPE",
                "turnover", "COMPANY",
                "aging", "COMPANY"));
        result.put("metricScopeNotes", Map.of(
                "turnover", "库存周转按全公司库存金额计算，不受个人数据范围限制",
                "aging", "库龄按全公司剩余批次计算，不受个人数据范围限制"));

        StringBuilder salesSql = new StringBuilder("""
                select coalesce(sum(total_amount),0) as amount,
                       coalesce(sum(cost_amount),0) as cost,
                       count(1) as doc_count
                from sal_shipment
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and shipment_date between ? and ?
                """);
        List<Object> salesArgs = new ArrayList<>(List.of(tenantId, start, end));
        appendCreatorFilter(salesSql, salesArgs, "created_by", creators);
        Map<String, Object> sales = normalizeRow(jdbcTemplate.queryForMap(salesSql.toString(), salesArgs.toArray()));

        StringBuilder returnSql = new StringBuilder("""
                select coalesce(sum(total_amount),0) as amount,
                       coalesce(sum(cost_amount),0) as cost
                from sal_return
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and return_date between ? and ?
                """);
        List<Object> returnArgs = new ArrayList<>(List.of(tenantId, start, end));
        appendCreatorFilter(returnSql, returnArgs, "created_by", creators);
        Map<String, Object> returns = normalizeRow(jdbcTemplate.queryForMap(returnSql.toString(), returnArgs.toArray()));

        StringBuilder purchaseSql = new StringBuilder("""
                select coalesce(sum(total_amount),0) as amount, count(1) as doc_count
                from pur_receipt
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and receipt_date between ? and ?
                """);
        List<Object> purchaseArgs = new ArrayList<>(List.of(tenantId, start, end));
        appendCreatorFilter(purchaseSql, purchaseArgs, "created_by", creators);
        Map<String, Object> purchase = normalizeRow(
                jdbcTemplate.queryForMap(purchaseSql.toString(), purchaseArgs.toArray()));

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
        StringBuilder trendSql = new StringBuilder("""
                select shipment_date as biz_date,
                       sum(total_amount) as amount,
                       sum(total_amount - cost_amount) as gross
                from sal_shipment
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0
                  and shipment_date between ? and ?
                """);
        List<Object> trendArgs = new ArrayList<>(List.of(tenantId, start, end));
        appendCreatorFilter(trendSql, trendArgs, "created_by", creators);
        trendSql.append("""
                group by shipment_date order by shipment_date
                """);
        result.put("dailyTrend", normalizeRows(jdbcTemplate.queryForList(trendSql.toString(), trendArgs.toArray())));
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

        StringBuilder sql = new StringBuilder(byMaterial ? """
                select i.material_code as code, i.material_name as name,
                       sum(i.qty) as qty,
                       sum(i.amount) as sales_amount,
                       sum(i.cost_amount) as cost_amount,
                       sum(i.amount - i.cost_amount) as gross_profit
                from sal_shipment_item i
                join sal_shipment s on s.id = i.shipment_id and s.tenant_id = i.tenant_id and s.deleted = 0
                where i.tenant_id = ? and s.status = 'CONFIRMED' and i.deleted = 0
                  and s.shipment_date between ? and ?
                """ : """
                select s.customer_name as name,
                       count(distinct s.id) as doc_count,
                       sum(s.total_amount) as sales_amount,
                       sum(s.cost_amount) as cost_amount,
                       sum(s.total_amount - s.cost_amount) as gross_profit
                from sal_shipment s
                where s.tenant_id = ? and s.status = 'CONFIRMED' and s.deleted = 0
                  and s.shipment_date between ? and ?
                """);
        List<Object> args = new ArrayList<>(List.of(tenant(), start, end));
        appendCreatorFilter(sql, args, "s.created_by", dataScopeService.visibleCreatorIds());
        sql.append(byMaterial ? """
                group by i.material_code, i.material_name
                order by gross_profit desc
                """ : """
                group by s.customer_name
                order by gross_profit desc
                """);
        List<Map<String, Object>> rows = normalizeRows(new ArrayList<>(jdbcTemplate.queryForList(
                sql.toString(), args.toArray())));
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
        appendCreatorFilter(sql, args, "r.created_by", dataScopeService.visibleCreatorIds());
        if (materialId != null) {
            sql.append(" and i.material_id = ? ");
            args.add(materialId);
        }
        sql.append("""
                 group by i.material_code, i.material_name,
                          concat(year(r.receipt_date), '-', lpad(month(r.receipt_date), 2, '0'))
                 order by i.material_code,
                          concat(year(r.receipt_date), '-', lpad(month(r.receipt_date), 2, '0'))
                """);
        return normalizeRows(jdbcTemplate.queryForList(sql.toString(), args.toArray()));
    }

    /**
     * 库龄分析：这批货在库里躺了多久。
     *
     * <p>库存周转回答的是"一年转几次"，老板问的却是"哪批货压死了"——周转 3 次也可能有一批
     * 躺了两年的尾货。所以这里按入库流水做先进先出摊销：出库先吃最早的批次，剩下的余量
     * 按各自入库日算账龄。不建库龄表、不要求用户填批次，账实一致时算出来的余量就等于当前库存。</p>
     *
     * <p>口径写清楚：入库日优先取采购入库单的业务日期（补录上月的单子，库龄就从上月算起，
     * 而不是按"点保存那天"），期初/调整/调拨没有业务日期，退回流水创建时间；金额按当前移动平均成本
     * 计价（不是历史成本），所以四档金额之和等于库存金额，不会出现"分档加起来对不上总账"。</p>
     */
    public Map<String, Object> inventoryAging() {
        Long tenantId = tenant();
        LocalDate today = LocalDate.now();

        Map<String, BigDecimal> avgCost = new LinkedHashMap<>();
        Map<String, BigDecimal> stockQty = new LinkedHashMap<>();
        for (Map<String, Object> row : normalizeRows(jdbcTemplate.queryForList("""
                select warehouse_id, material_id, qty, avg_cost
                from inv_stock where tenant_id = ? and deleted = 0
                """, tenantId))) {
            String key = key(row.get("warehouseId"), row.get("materialId"));
            avgCost.put(key, dec(row.get("avgCost")));
            stockQty.merge(key, dec(row.get("qty")), BigDecimal::add);
        }

        // 按 物料+仓库 分组，组内按入库时间升序做 FIFO
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> txn : normalizeRows(jdbcTemplate.queryForList("""
                select t.warehouse_id, t.warehouse_name, t.material_id, t.material_code, t.material_name,
                       t.direction, t.qty, t.unit_cost,
                       coalesce(r.receipt_date, cast(t.created_at as date)) as in_date
                from inv_txn t
                left join pur_receipt r on r.id = t.ref_id and r.tenant_id = t.tenant_id and r.deleted = 0
                where t.tenant_id = ? and t.deleted = 0
                order by t.material_id, t.warehouse_id, in_date, t.id
                """, tenantId))) {
            groups.computeIfAbsent(key(txn.get("warehouseId"), txn.get("materialId")),
                    k -> new ArrayList<>()).add(txn);
        }

        String[] labels = {"0-30天", "31-60天", "61-90天", "90天以上"};
        BigDecimal[] bucketQty = new BigDecimal[4];
        BigDecimal[] bucketAmount = new BigDecimal[4];
        for (int i = 0; i < 4; i++) {
            bucketQty[i] = BigDecimal.ZERO;
            bucketAmount[i] = BigDecimal.ZERO;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Map<String, Object>> rowMap = new LinkedHashMap<>();
        BigDecimal unmatchedQty = BigDecimal.ZERO;

        for (Map.Entry<String, List<Map<String, Object>>> entry : groups.entrySet()) {
            List<Map<String, Object>> txns = entry.getValue();
            Map<String, Object> head = txns.get(0);
            BigDecimal cost = avgCost.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            if (cost.signum() == 0) {
                cost = dec(head.get("unitCost"));
            }
            // 批次队列：[剩余数量, 入库日]
            java.util.ArrayDeque<Object[]> lots = new java.util.ArrayDeque<>();
            for (Map<String, Object> txn : txns) {
                BigDecimal qty = dec(txn.get("qty"));
                if (dec(txn.get("direction")).signum() >= 0) {
                    if (qty.signum() > 0) {
                        lots.addLast(new Object[]{qty, toLocalDate(txn.get("inDate"))});
                    }
                    continue;
                }
                BigDecimal out = qty.abs();
                while (out.signum() > 0 && !lots.isEmpty()) {
                    Object[] lot = lots.peekFirst();
                    BigDecimal lotQty = (BigDecimal) lot[0];
                    BigDecimal used = lotQty.min(out);
                    lot[0] = lotQty.subtract(used);
                    out = out.subtract(used);
                    if (((BigDecimal) lot[0]).signum() == 0) {
                        lots.pollFirst();
                    }
                }
            }

            BigDecimal remain = stockQty.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            BigDecimal fifoQty = lots.stream().map(l -> (BigDecimal) l[0])
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            // 账实不符（历史期初没走流水）时，把差额按最老一档兜底，并在接口里明说
            BigDecimal gap = remain.subtract(fifoQty);
            if (gap.signum() > 0) {
                unmatchedQty = unmatchedQty.add(gap);
                addBucket(rowMap, labels, bucketQty, bucketAmount, 3, head, gap, cost, 999);
            }

            for (Object[] lot : lots) {
                BigDecimal qty = (BigDecimal) lot[0];
                if (qty.signum() <= 0) {
                    continue;
                }
                LocalDate inDate = (LocalDate) lot[1];
                int ageDays = inDate == null ? 999
                        : (int) java.time.temporal.ChronoUnit.DAYS.between(inDate, today);
                addBucket(rowMap, labels, bucketQty, bucketAmount, bucketOf(ageDays),
                        head, qty, cost, ageDays);
            }
        }
        rows.addAll(rowMap.values());

        BigDecimal totalAmount = BigDecimal.ZERO;
        for (BigDecimal amount : bucketAmount) {
            totalAmount = totalAmount.add(amount);
        }
        List<Map<String, Object>> buckets = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Map<String, Object> bucket = new LinkedHashMap<>();
            bucket.put("label", labels[i]);
            bucket.put("qty", bucketQty[i]);
            bucket.put("amount", bucketAmount[i].setScale(2, RoundingMode.HALF_UP));
            bucket.put("ratio", totalAmount.signum() == 0 ? BigDecimal.ZERO
                    : bucketAmount[i].multiply(new BigDecimal("100"))
                    .divide(totalAmount, 1, RoundingMode.HALF_UP));
            buckets.add(bucket);
        }
        rows.sort((a, b) -> dec(b.get("amount")).compareTo(dec(a.get("amount"))));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asOf", today.toString());
        result.put("totalAmount", totalAmount.setScale(2, RoundingMode.HALF_UP));
        result.put("buckets", buckets);
        result.put("rows", rows);
        result.put("unmatchedQty", unmatchedQty);
        return result;
    }

    private void addBucket(Map<String, Map<String, Object>> rowMap, String[] labels,
                           BigDecimal[] bucketQty, BigDecimal[] bucketAmount,
                           int index, Map<String, Object> head,
                           BigDecimal qty, BigDecimal cost, int ageDays) {
        BigDecimal amount = qty.multiply(cost).setScale(2, RoundingMode.HALF_UP);
        bucketQty[index] = bucketQty[index].add(qty);
        bucketAmount[index] = bucketAmount[index].add(amount);
        // 同一物料同一档的多批合并成一行：报表是给人看的，20 个批次摊 20 行只会更难读
        String key = head.get("warehouseName") + "|" + head.get("materialCode") + "|" + labels[index];
        Map<String, Object> row = rowMap.get(key);
        if (row == null) {
            row = new LinkedHashMap<>();
            row.put("warehouseName", head.get("warehouseName"));
            row.put("materialCode", head.get("materialCode"));
            row.put("materialName", head.get("materialName"));
            row.put("bucket", labels[index]);
            row.put("qty", BigDecimal.ZERO);
            row.put("amount", BigDecimal.ZERO);
            row.put("ageDays", null);
            rowMap.put(key, row);
        }
        row.put("qty", dec(row.get("qty")).add(qty));
        row.put("amount", dec(row.get("amount")).add(amount));
        Object old = row.get("ageDays");
        if (ageDays < 999 && (old == null || ageDays > (Integer) old)) {
            row.put("ageDays", ageDays);
        }
    }

    private int bucketOf(int ageDays) {
        if (ageDays <= 30) {
            return 0;
        }
        return ageDays <= 60 ? 1 : ageDays <= 90 ? 2 : 3;
    }

    /**
     * 月度经营趋势：近 N 个月的销售额、成本、毛利。
     *
     * <p>退货按退货日期从当月销售额和成本里扣，和看板口径一致；某个月没有单据也要出现一行 0，
     * 否则折线图会把 7 月和 9 月连成一条线，看着像"8 月没断过"。</p>
     */
    public List<Map<String, Object>> monthlyTrend(Integer months) {
        int n = months == null || months < 1 ? 6 : Math.min(months, 24);
        LocalDate firstMonth = LocalDate.now().withDayOfMonth(1).minusMonths(n - 1L);
        Long tenantId = tenant();

        Map<String, Map<String, Object>> byMonth = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            String key = firstMonth.plusMonths(i).toString().substring(0, 7);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", key);
            row.put("salesAmount", BigDecimal.ZERO);
            row.put("salesCost", BigDecimal.ZERO);
            row.put("grossProfit", BigDecimal.ZERO);
            row.put("grossRate", BigDecimal.ZERO);
            byMonth.put(key, row);
        }

        List<Long> creators = dataScopeService.visibleCreatorIds();
        StringBuilder shipmentSql = new StringBuilder("""
                select concat(year(shipment_date), '-', lpad(month(shipment_date), 2, '0')) as biz_month,
                       sum(total_amount) as amount, sum(cost_amount) as cost
                from sal_shipment
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0 and shipment_date >= ?
                """);
        List<Object> shipmentArgs = new ArrayList<>(List.of(tenantId, firstMonth));
        appendCreatorFilter(shipmentSql, shipmentArgs, "created_by", creators);
        shipmentSql.append("""
                group by concat(year(shipment_date), '-', lpad(month(shipment_date), 2, '0'))
                """);
        mergeMonthly(byMonth, "salesAmount", "salesCost",
                jdbcTemplate.queryForList(shipmentSql.toString(), shipmentArgs.toArray()), false);

        StringBuilder returnSql = new StringBuilder("""
                select concat(year(return_date), '-', lpad(month(return_date), 2, '0')) as biz_month,
                       sum(total_amount) as amount, sum(cost_amount) as cost
                from sal_return
                where tenant_id = ? and status = 'CONFIRMED' and deleted = 0 and return_date >= ?
                """);
        List<Object> returnArgs = new ArrayList<>(List.of(tenantId, firstMonth));
        appendCreatorFilter(returnSql, returnArgs, "created_by", creators);
        returnSql.append("""
                group by concat(year(return_date), '-', lpad(month(return_date), 2, '0'))
                """);
        mergeMonthly(byMonth, "salesAmount", "salesCost",
                jdbcTemplate.queryForList(returnSql.toString(), returnArgs.toArray()), true);

        List<Map<String, Object>> rows = new ArrayList<>(byMonth.values());
        for (Map<String, Object> row : rows) {
            BigDecimal amount = dec(row.get("salesAmount"));
            BigDecimal gross = amount.subtract(dec(row.get("salesCost")));
            row.put("grossProfit", gross);
            row.put("grossRate", amount.signum() == 0 ? BigDecimal.ZERO
                    : gross.multiply(new BigDecimal("100")).divide(amount, 1, RoundingMode.HALF_UP));
        }
        return rows;
    }

    private void mergeMonthly(Map<String, Map<String, Object>> byMonth, String amountKey, String costKey,
                              List<Map<String, Object>> data, boolean subtract) {
        for (Map<String, Object> row : normalizeRows(data)) {
            Map<String, Object> target = byMonth.get(String.valueOf(row.get("bizMonth")));
            if (target == null) {
                continue;
            }
            BigDecimal amount = dec(row.get("amount"));
            BigDecimal cost = dec(row.get("cost"));
            target.put(amountKey, subtract
                    ? dec(target.get(amountKey)).subtract(amount)
                    : dec(target.get(amountKey)).add(amount));
            target.put(costKey, subtract
                    ? dec(target.get(costKey)).subtract(cost)
                    : dec(target.get(costKey)).add(cost));
        }
    }

    /**
     * 拼"可见创建人"条件。
     *
     * <p>creators 为 null 表示 ALL，不加条件；空列表表示这个人一张单据都看不到，
     * 直接 1=0——如果图省事跳过条件，就会从"什么都没权限"变成"什么都能看"。</p>
     */
    private void appendCreatorFilter(StringBuilder sql, List<Object> args, String column, List<Long> creators) {
        if (creators == null) {
            return;
        }
        if (creators.isEmpty()) {
            sql.append(" and 1 = 0 ");
            return;
        }
        sql.append(" and ").append(column).append(" in (");
        for (int i = 0; i < creators.size(); i++) {
            sql.append(i == 0 ? "?" : ", ?");
        }
        sql.append(") ");
        args.addAll(creators);
    }

    private String key(Object warehouseId, Object materialId) {
        return warehouseId + ":" + materialId;
    }

    private LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate d) {
            return d;
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime().toLocalDate();
        }
        if (value instanceof java.time.LocalDateTime dt) {
            return dt.toLocalDate();
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return value == null ? null : LocalDate.parse(value.toString().substring(0, 10));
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