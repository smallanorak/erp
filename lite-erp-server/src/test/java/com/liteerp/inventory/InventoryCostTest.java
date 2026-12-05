package com.liteerp.inventory;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.enums.BizType;
import com.liteerp.common.exception.BizException;
import com.liteerp.inventory.dto.StockChangeCommand;
import com.liteerp.inventory.dto.StockChangeResult;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 库存核心算法测试：移动加权平均成本、金额结转、超量出库拦截。
 *
 * <p>这些断言就是"账能不能对上"的底线。改动 InventoryService 时先跑它。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InventoryCostTest {

    private static final long TENANT = 1L;

    @Autowired
    private InventoryService inventoryService;
    @Autowired
    private MdWarehouseMapper warehouseMapper;
    @Autowired
    private MdMaterialMapper materialMapper;

    private Long warehouseId;
    private Long materialId;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT, 7001L, "admin");

        MdWarehouse warehouse = new MdWarehouse();
        warehouse.setCode("T-WH-" + System.nanoTime());
        warehouse.setName("测试仓");
        warehouse.setStatus(1);
        warehouseMapper.insert(warehouse);
        warehouseId = warehouse.getId();

        MdMaterial material = new MdMaterial();
        material.setCode("T-M-" + System.nanoTime());
        material.setName("测试物料");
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
    @DisplayName("两次不同单价入库后，平均成本按加权平均")
    void movingAverageCost() {
        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "100", "10"));
        StockChangeResult second = inventoryService.changeStock(
                command(BizType.PUR_RECEIPT, "100", "20"));

        // (100*10 + 100*20) / 200 = 15
        assertThat(second.getAfterQty()).isEqualByComparingTo("200");
        // 成本看库存表里的移动平均价，而不是本次入库单价
        java.math.BigDecimal avgCost = jdbcTemplate.queryForObject("""
                        select avg_cost from inv_stock
                        where tenant_id = ? and warehouse_id = ? and material_id = ?
                        """, java.math.BigDecimal.class, TENANT, warehouseId, materialId);
        assertThat(avgCost).isEqualByComparingTo("15");
    }

    @Test
    @DisplayName("出库按当前平均成本结转，金额与数量同时递减")
    void outboundUsesAvgCost() {
        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "100", "10"));
        StockChangeResult out = inventoryService.changeStock(
                command(BizType.SAL_SHIPMENT, "40", null));

        assertThat(out.getUnitCost()).isEqualByComparingTo("10");
        assertThat(out.getAmount()).isEqualByComparingTo("400");
        assertThat(out.getAfterQty()).isEqualByComparingTo("60");
    }

    @Test
    @DisplayName("出库超过库存必须被拦下，错误码 2001")
    void outboundOverStockRejected() {
        inventoryService.changeStock(command(BizType.PUR_RECEIPT, "10", "10"));

        assertThatThrownBy(() -> inventoryService.changeStock(
                command(BizType.SAL_SHIPMENT, "11", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("库存");
    }

    @Test
    @DisplayName("保质期物料入库自动推算到期日")
    void expiryComputedFromShelfLife() {
        MdMaterial material = materialMapper.selectById(materialId);
        material.setShelfLifeDays(180);
        materialMapper.updateById(material);

        StockChangeCommand cmd = command(BizType.PUR_RECEIPT, "5", "10");
        cmd.setBatchNo("B-" + System.nanoTime());
        inventoryService.changeStock(cmd);

        var batches = inventoryService.expiringBatches(200);
        assertThat(batches).isNotEmpty();
        assertThat(batches.get(0).get("expiryDate")).isNotNull();
        assertThat((Long) batches.get(0).get("shelfDays")).isBetween(170L, 181L);
    }

    private StockChangeCommand command(BizType type, String qty, String unitCost) {
        return StockChangeCommand.builder()
                .bizType(type)
                .docNo("TEST-" + System.nanoTime())
                .warehouseId(warehouseId)
                .materialId(materialId)
                .qty(new BigDecimal(qty))
                .unitCost(unitCost == null ? null : new BigDecimal(unitCost))
                .build();
    }
}
