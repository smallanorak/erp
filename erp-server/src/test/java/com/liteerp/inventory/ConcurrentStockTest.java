package com.liteerp.inventory;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.enums.BizType;
import com.liteerp.common.exception.BizException;
import com.liteerp.inventory.dto.StockChangeCommand;
import com.liteerp.inventory.service.InventoryService;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 并发扣减：两个线程同时出同一批货，只能成功一个。
 *
 * <p>这里**不能**加 @Transactional —— 测试事务会把两个线程的写入裹在一起，
 * 锁永远等不到提交，等于什么都没测。所以每个用例自己清理数据。
 */
@SpringBootTest
@ActiveProfiles("test")
class ConcurrentStockTest {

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

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        if (materialId != null) {
            jdbcTemplate.update("delete from inv_txn where material_id = ?", materialId);
            jdbcTemplate.update("delete from inv_stock where material_id = ?", materialId);
            jdbcTemplate.update("delete from md_material where id = ?", materialId);
        }
        if (warehouseId != null) {
            jdbcTemplate.update("delete from md_warehouse where id = ?", warehouseId);
        }
    }

    @Test
    @DisplayName("库存 15，两个线程各出 10：一次成功一次被拦，库存不为负")
    void concurrentShipmentOnlyOneWins() throws Exception {
        prepare(15);

        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        for (int i = 0; i < 2; i++) {
            pool.submit(() -> {
                try {
                    TenantContext.set(TENANT, 7001L, "admin");
                    start.await();
                    inventoryService.changeStock(StockChangeCommand.builder()
                            .bizType(BizType.SAL_SHIPMENT)
                            .docNo("CC-" + System.nanoTime())
                            .warehouseId(warehouseId)
                            .materialId(materialId)
                            .qty(new BigDecimal("10"))
                            .build());
                    success.incrementAndGet();
                } catch (BizException e) {
                    rejected.incrementAndGet();
                } catch (Exception e) {
                    // 锁等待超时/死锁也算没成功，但要让断言把它暴露出来
                    rejected.incrementAndGet();
                } finally {
                    TenantContext.clear();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

        BigDecimal left = jdbcTemplate.queryForObject("""
                select qty from inv_stock where tenant_id = ? and warehouse_id = ? and material_id = ?
                """, BigDecimal.class, TENANT, warehouseId, materialId);

        assertThat(success.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
        assertThat(left).isEqualByComparingTo("5");
    }

    private void prepare(int qty) {
        TenantContext.set(TENANT, 7001L, "admin");

        MdWarehouse warehouse = new MdWarehouse();
        warehouse.setCode("CC-WH-" + System.nanoTime());
        warehouse.setName("并发测试仓");
        warehouse.setStatus(1);
        warehouseMapper.insert(warehouse);
        warehouseId = warehouse.getId();

        MdMaterial material = new MdMaterial();
        material.setCode("CC-M-" + System.nanoTime());
        material.setName("并发测试物料");
        material.setUnitName("个");
        material.setBatchManaged(0);
        material.setStatus(1);
        materialMapper.insert(material);
        materialId = material.getId();

        inventoryService.changeStock(StockChangeCommand.builder()
                .bizType(BizType.PUR_RECEIPT)
                .docNo("CC-INIT-" + System.nanoTime())
                .warehouseId(warehouseId)
                .materialId(materialId)
                .qty(new BigDecimal(String.valueOf(qty)))
                .unitCost(new BigDecimal("10"))
                .build());
    }
}