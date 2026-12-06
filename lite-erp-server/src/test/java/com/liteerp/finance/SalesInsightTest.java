package com.liteerp.finance;

import com.liteerp.common.context.TenantContext;
import com.liteerp.finance.service.ReportService;
import com.liteerp.sales.service.SalesOrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v1.7 老板视角的三张新报表：库龄、月度趋势、最近成交价。
 *
 * <p>库龄这一段是全仓最容易算错的地方——先进先出摊销只要错一位，四档金额加起来就和总账对不上，
 * 而"对不上"这件事在报表上没人看得出来，只有老板拍脑袋按 90 天以上那格去清货时才会发现清的是一批新货。
 * 所以这里逐档断言数量与金额，并且断言四档合计等于库存金额。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SalesInsightTest {

    private static final long TENANT = 1L;
    private static long SEQ = 880_000L;

    @Autowired
    private ReportService reportService;
    @Autowired
    private SalesOrderService orderService;
    @Autowired
    private JdbcTemplate jdbc;

    private long warehouseId;
    private long materialId;
    private long customerId;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT, 7101L, "admin");
        warehouseId = nextId();
        materialId = nextId();
        customerId = nextId();

        jdbc.update("""
                insert into md_warehouse (id, tenant_id, code, name, status)
                values (?, ?, ?, ?, 1)
                """, warehouseId, TENANT, "IN-WH-" + warehouseId, "分析测试仓");
        jdbc.update("""
                insert into md_material (id, tenant_id, code, name, unit_name, purchase_price, sale_price, status)
                values (?, ?, ?, ?, '个', 8, 20, 1)
                """, materialId, TENANT, "IN-M-" + materialId, "分析测试物料");
        jdbc.update("""
                insert into md_customer (id, tenant_id, code, name, status)
                values (?, ?, ?, ?, 1)
                """, customerId, TENANT, "IN-C-" + customerId, "分析测试客户");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private long nextId() {
        return SEQ++;
    }

    private void inbound(long qty, int daysAgo) {
        jdbc.update("""
                insert into inv_txn (id, tenant_id, biz_type, direction, warehouse_id, warehouse_name,
                                     material_id, material_code, material_name, unit_name, qty, unit_cost, amount, created_at)
                values (?, ?, 'PUR_RECEIPT', 1, ?, '分析测试仓', ?, ?, '分析测试物料', '个', ?, 10, ?, ?)
                """, nextId(), TENANT, warehouseId, materialId, "IN-M-" + materialId,
                qty, qty * 10, LocalDate.now().minusDays(daysAgo).atTime(9, 0));
    }

    private void outbound(long qty) {
        jdbc.update("""
                insert into inv_txn (id, tenant_id, biz_type, direction, warehouse_id, warehouse_name,
                                     material_id, material_code, material_name, unit_name, qty, unit_cost, amount, created_at)
                values (?, ?, 'SAL_SHIP', -1, ?, '分析测试仓', ?, ?, '分析测试物料', '个', ?, 10, ?, ?)
                """, nextId(), TENANT, warehouseId, materialId, "IN-M-" + materialId,
                qty, qty * 10, LocalDate.now().atTime(10, 0));
    }

    private void stock(long qty, String avgCost) {
        jdbc.update("""
                insert into inv_stock (id, tenant_id, warehouse_id, warehouse_name, material_id,
                                       material_code, material_name, unit_name, qty, avg_cost)
                values (?, ?, ?, '分析测试仓', ?, ?, '分析测试物料', '个', ?, ?)
                """, nextId(), TENANT, warehouseId, materialId, "IN-M-" + materialId,
                qty, new BigDecimal(avgCost));
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("库龄：先进先出摊销，老的先出、新的留下")
    void agingIsFifo() {
        inbound(10, 120);   // 全被吃掉
        inbound(10, 70);    // 吃掉 5，剩 5 → 61-90 档
        inbound(10, 20);    // 一件没动 → 0-30 档
        outbound(15);
        stock(15, "10");

        Map<String, Object> result = reportService.inventoryAging();
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) result.get("buckets");

        assertThat(buckets).hasSize(4);
        assertThat(buckets.get(0).get("label")).isEqualTo("0-30天");
        assertThat(qty(buckets.get(0))).isEqualByComparingTo("10");
        assertThat(amount(buckets.get(0))).isEqualByComparingTo("100.00");
        assertThat(qty(buckets.get(1))).isEqualByComparingTo("0");
        assertThat(qty(buckets.get(2))).isEqualByComparingTo("5");
        assertThat(amount(buckets.get(2))).isEqualByComparingTo("50.00");
        assertThat(qty(buckets.get(3))).isEqualByComparingTo("0");

        // 四档合计必须等于库存金额，这是报表能不能拿去对账的底线
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> bucket : buckets) {
            sum = sum.add(amount(bucket));
        }
        assertThat(sum).isEqualByComparingTo((BigDecimal) result.get("totalAmount"));
        assertThat(result.get("totalAmount").toString()).isEqualTo("150.00");
        assertThat(new BigDecimal(result.get("unmatchedQty").toString())).isEqualByComparingTo("0");
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("库龄：期初库存没有流水时落到 90 天以上，并如实报出差额")
    void agingReportsUnmatchedStock() {
        inbound(10, 10);
        outbound(4);
        // 系统里还有 16 件，但流水只解释得了 6 件（历史期初直接建账）
        stock(16, "10");

        Map<String, Object> result = reportService.inventoryAging();
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) result.get("buckets");

        assertThat(qty(buckets.get(0))).isEqualByComparingTo("6");
        assertThat(qty(buckets.get(3))).isEqualByComparingTo("10");
        assertThat(amount(buckets.get(3))).isEqualByComparingTo("100.00");
        assertThat(new BigDecimal(result.get("unmatchedQty").toString())).isEqualByComparingTo("10");
        assertThat(amount(buckets.get(0)).add(amount(buckets.get(3))))
                .isEqualByComparingTo((BigDecimal) result.get("totalAmount"));
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("月度趋势：没有单据的月份也要出现，且退货从当月扣回")
    void monthlyTrendFillsEmptyMonths() {
        // 报表按数据范围只统计"本人创建"的单据，测试数据必须带上 created_by，否则会被过滤掉
        long me = 7101L;
        // 别的测试类可能已在当月写入单据，这里按基线差值断言，避免依赖测试执行顺序
        String monthStart = LocalDate.now().withDayOfMonth(1).toString();
        BigDecimal shipBase = jdbc.queryForObject(
                "select coalesce(sum(total_amount),0) from sal_shipment where tenant_id=? and status='CONFIRMED'"
                        + " and deleted=0 and created_by=? and shipment_date>=?",
                BigDecimal.class, TENANT, me, monthStart);
        BigDecimal retBase = jdbc.queryForObject(
                "select coalesce(sum(total_amount),0) from sal_return where tenant_id=? and status='CONFIRMED'"
                        + " and deleted=0 and created_by=? and return_date>=?",
                BigDecimal.class, TENANT, me, monthStart);

        long shipmentId = nextId();
        jdbc.update("""
                insert into sal_shipment (id, tenant_id, doc_no, customer_id, customer_name, warehouse_id,
                                          warehouse_name, shipment_date, status, total_amount, cost_amount,
                                          created_by, deleted)
                values (?, ?, ?, ?, '分析测试客户', ?, '分析测试仓', ?, 'CONFIRMED', 1000, 700, ?, 0)
                """, shipmentId, TENANT, "IN-SHIP-" + shipmentId, customerId, warehouseId, LocalDate.now(), me);

        long returnId = nextId();
        jdbc.update("""
                insert into sal_return (id, tenant_id, doc_no, customer_id, customer_name, warehouse_id,
                                        warehouse_name, return_date, status, total_amount, cost_amount,
                                        created_by, deleted)
                values (?, ?, ?, ?, '分析测试客户', ?, '分析测试仓', ?, 'CONFIRMED', 200, 140, ?, 0)
                """, returnId, TENANT, "IN-RET-" + returnId, customerId, warehouseId, LocalDate.now(), me);

        List<Map<String, Object>> trend = reportService.monthlyTrend(3);

        assertThat(trend).hasSize(3);
        assertThat(trend.get(2).get("month")).isEqualTo(LocalDate.now().toString().substring(0, 7));
        Map<String, Object> current = trend.get(2);
        assertThat(new BigDecimal(current.get("salesAmount").toString()))
                .isEqualByComparingTo(shipBase.subtract(retBase).add(new BigDecimal("800")));
        assertThat(new BigDecimal(current.get("salesCost").toString()))
                .isEqualByComparingTo(new BigDecimal("560"));
        assertThat(new BigDecimal(current.get("grossProfit").toString())).isEqualByComparingTo("240");
        assertThat(new BigDecimal(current.get("grossRate").toString())).isEqualByComparingTo("30.0");
        // 前两个月没单据，仍然要有 0 行
        assertThat(new BigDecimal(trend.get(0).get("salesAmount").toString())).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("最近成交价：优先取该客户的，没有才退回全局最近一次")
    void lastDealPrefersCustomerHistory() {
        long otherCustomerId = nextId();
        insertShipment(nextId(), customerId, 30, "18.0000");
        insertShipment(nextId(), otherCustomerId, 3, "25.0000");

        SalesOrderService.LastDeal own = orderService.lastDeal(materialId, customerId);
        assertThat(own).isNotNull();
        assertThat(own.price()).isEqualByComparingTo("18.0000");
        assertThat(own.dealDate()).isEqualTo(LocalDate.now().minusDays(30));

        // 新客户没有历史：退回全局最近一次，客户名一并带出来，避免被误读成"这个客户的历史价"
        SalesOrderService.LastDeal stranger = orderService.lastDeal(materialId, otherCustomerId + 9999);
        assertThat(stranger).isNotNull();
        assertThat(stranger.price()).isEqualByComparingTo("25.0000");
        assertThat(stranger.customerName()).isNotBlank();
    }

    private void insertShipment(long shipmentId, long buyerId, int daysAgo, String price) {
        jdbc.update("""
                insert into sal_shipment (id, tenant_id, doc_no, customer_id, customer_name, warehouse_id,
                                          warehouse_name, shipment_date, status, total_amount, cost_amount)
                values (?, ?, ?, ?, '分析测试客户', ?, '分析测试仓', ?, 'CONFIRMED', 100, 60)
                """, shipmentId, TENANT, "IN-LD-" + shipmentId, buyerId, warehouseId,
                LocalDate.now().minusDays(daysAgo));
        jdbc.update("""
                insert into sal_shipment_item (id, tenant_id, shipment_id, material_id, material_code,
                                               material_name, unit_name, qty, price, amount, cost_amount)
                values (?, ?, ?, ?, ?, '分析测试物料', '个', 1, ?, 100, 60)
                """, nextId(), TENANT, shipmentId, materialId, "IN-M-" + materialId,
                new BigDecimal(price));
    }

    private BigDecimal qty(Map<String, Object> bucket) {
        return new BigDecimal(bucket.get("qty").toString());
    }

    private BigDecimal amount(Map<String, Object> bucket) {
        return new BigDecimal(bucket.get("amount").toString());
    }
}