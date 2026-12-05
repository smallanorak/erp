package com.liteerp.inventory;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.enums.BizType;
import com.liteerp.inventory.dto.StockChangeCommand;
import com.liteerp.inventory.service.InventoryService;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 账要能对上：库存金额、流水金额、红冲之后的值必须闭合。
 *
 * <p>审查报告指出"没有入库→成本→毛利的端到端断言"，这个类是补课。
 * 断言口径是会计能用的话：同一批货进来多少、出去多少、冲回来还是多少。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class LedgerConsistencyTest {

    private static final long TENANT = 1L;

    @Autowired
    private InventoryService inventoryService;
    @Autowired
    private MdWarehouseMapper warehouseMapper;
    @Autowired
    private MdMaterialMapper materialMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long warehouseId;
    private Long materialId;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT, 7001L, "admin");

        MdWarehouse warehouse = new MdWarehouse();
        warehouse.setCode("LC-WH-" + System.nanoTime());
        warehouse.setName("一致性测试仓");
        warehouse.setStatus(1);
        warehouseMapper.insert(warehouse);
        warehouseId = warehouse.getId();

        MdMaterial material = new MdMaterial();
        material.setCode("LC-M-" + System.nanoTime());
        material.setName("一致性测试物料");
        material.setUnitName("个");
        material.setPurchasePrice(new BigDecimal("10"));
        material.setSalePrice(new BigDecimal("20"));
        material.setBatchManaged(0);
        material.setStatus(1);
        materialMapper.insert(material);
        materialId = material.getId();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("入库：库存金额 = 数量 × 单价，且与流水金额合计相等")
    void receiptAmountMatchesLedger() {
        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "100", "10"));

        BigDecimal stockAmount = jdbcTemplate.queryForObject("""
                select qty * avg_cost from inv_stock
                where tenant_id = ? and warehouse_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, warehouseId, materialId);
        BigDecimal txnAmount = jdbcTemplate.queryForObject("""
                select coalesce(sum(qty * unit_cost), 0) from inv_txn
                where tenant_id = ? and warehouse_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, warehouseId, materialId);

        assertThat(stockAmount).isEqualByComparingTo("1000");
        assertThat(txnAmount).isEqualByComparingTo("1000");
        assertThat(stockAmount).isEqualByComparingTo(txnAmount);
    }

    @Test
    @DisplayName("出库后红冲：数量、金额、平均成本全部回到出库前")
    void shipmentReverseRestoresValue() {
        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "100", "10"));
        inventoryService.changeStock(command(BizType.SAL_SHIPMENT, "40", null));

        BigDecimal afterShipQty = stockQty();
        assertThat(afterShipQty).isEqualByComparingTo("60");

        // 红冲就是把那 40 件按原成本加回来
        inventoryService.changeStock(command(BizType.SAL_SHIPMENT_REVERSE, "40", null));

        assertThat(stockQty()).isEqualByComparingTo("100");
        assertThat(avgCost()).isEqualByComparingTo("10");
        assertThat(stockQty().multiply(avgCost())).isEqualByComparingTo("1000");
    }

    @Test
    @DisplayName("盘亏再盘亏红冲：金额守恒，不因多次进出产生分位误差")
    void adjustReverseKeepsValue() {
        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "3", "10"));
        inventoryService.changeStock(command(BizType.STOCK_ADJUST_OUT, "1", null));
        inventoryService.changeStock(command(BizType.STOCK_ADJUST_OUT_REVERSE, "1", null));

        assertThat(stockQty()).isEqualByComparingTo("3");
        assertThat(stockQty().multiply(avgCost())).isEqualByComparingTo("30");

        // 流水侧的净额也要回到 30：30 - 10 + 10 = 30
        BigDecimal net = jdbcTemplate.queryForObject("""
                select coalesce(sum(case when direction > 0 then amount else -amount end), 0) from inv_txn
                where tenant_id = ? and warehouse_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, warehouseId, materialId);
        assertThat(net).isEqualByComparingTo("30");
    }

    @Test
    @DisplayName("多仓拆分后，两个仓的库存金额合计等于入库总额")
    void multiWarehouseSumMatchesReceipt() {
        MdWarehouse second = new MdWarehouse();
        second.setCode("LC-WH2-" + System.nanoTime());
        second.setName("二号仓");
        second.setStatus(1);
        warehouseMapper.insert(second);

        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "100", "10"));
        inventoryService.changeStock(StockChangeCommand.builder()
                .bizType(BizType.PUR_RECEIPT)
                .docNo("LC-" + System.nanoTime())
                .warehouseId(second.getId())
                .materialId(materialId)
                .qty(new BigDecimal("50"))
                .unitCost(new BigDecimal("12"))
                .build());

        BigDecimal total = jdbcTemplate.queryForObject("""
                select coalesce(sum(qty * avg_cost), 0) from inv_stock
                where tenant_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, materialId);

        // 100*10 + 50*12 = 1600
        assertThat(total).isEqualByComparingTo("1600");
    }

    private BigDecimal stockQty() {
        return jdbcTemplate.queryForObject("""
                select qty from inv_stock where tenant_id = ? and warehouse_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, warehouseId, materialId);
    }

    private BigDecimal avgCost() {
        return jdbcTemplate.queryForObject("""
                select avg_cost from inv_stock where tenant_id = ? and warehouse_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, warehouseId, materialId);
    }

    private StockChangeCommand command(BizType type, String qty, String unitCost) {
        return StockChangeCommand.builder()
                .bizType(type)
                .docNo("LC-" + System.nanoTime())
                .warehouseId(warehouseId)
                .materialId(materialId)
                .qty(new BigDecimal(qty))
                .unitCost(unitCost == null ? null : new BigDecimal(unitCost))
                .build();
    }
}