package com.liteerp.sample;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.context.TenantContext;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdSupplier;
import com.liteerp.masterdata.entity.MdUnit;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.service.MdCustomerService;
import com.liteerp.masterdata.service.MdMaterialService;
import com.liteerp.masterdata.service.MdSupplierService;
import com.liteerp.masterdata.service.MdUnitService;
import com.liteerp.masterdata.service.MdWarehouseService;
import com.liteerp.purchase.dto.PurchaseOrderRequest;
import com.liteerp.purchase.dto.PurchaseReceiptRequest;
import com.liteerp.purchase.entity.PurOrderItem;
import com.liteerp.purchase.mapper.PurOrderMapper;
import com.liteerp.purchase.service.PurchaseOrderService;
import com.liteerp.purchase.service.PurchaseReceiptService;
import com.liteerp.sales.dto.SalesOrderRequest;
import com.liteerp.sales.dto.SalesShipmentRequest;
import com.liteerp.sales.entity.SalOrderItem;
import com.liteerp.sales.mapper.SalOrderMapper;
import com.liteerp.sales.service.SalesOrderService;
import com.liteerp.sales.service.SalesShipmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 内置样例数据：3 个客户、5 个物料、2 张单据。
 *
 * <p>给第一次打开系统的人一条"看得懂"的路：不用先想清楚自己的编码规则，
 * 点一下就能在报表、库存、往来账里看到真实数字，再决定留还是清。</p>
 *
 * <p>主数据按编码复用，单据按"该类单据一张都没有"才建，因此重复调用不会灌出第二套账。
 * 批次管理的物料带批次号入库，其中 O 型密封圈刻意做成临期，用来看效期预警。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SampleDataService {

    private final MdUnitService unitService;
    private final MdWarehouseService warehouseService;
    private final MdMaterialService materialService;
    private final MdSupplierService supplierService;
    private final MdCustomerService customerService;
    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseReceiptService purchaseReceiptService;
    private final SalesOrderService salesOrderService;
    private final SalesShipmentService salesShipmentService;
    private final PurOrderMapper purOrderMapper;
    private final SalOrderMapper salOrderMapper;
    private final JdbcTemplate jdbcTemplate;

    /** 导入结果：字段是"导入完成后的账套现状"，skippedExisting 表示因已有单据而跳过建单 */
    public record SampleResult(long customers, long materials, long purchaseDocs, long salesDocs,
                               boolean skippedExisting) {
    }

    /** 账套现状的四个计数，status 与 importSample 共用，避免口径漂移 */
    private record Counts(long customers, long materials, long purchaseDocs, long salesDocs) {
    }

    /** 已有多少主数据、单据，向导据此决定要不要提示"会覆盖/会追加" */
    public Map<String, Object> status() {
        Counts c = counts();
        return Map.of(
                "customers", c.customers(),
                "materials", c.materials(),
                "purchaseDocs", c.purchaseDocs(),
                "salesDocs", c.salesDocs(),
                "blank", c.customers() == 0 && c.materials() == 0 && c.purchaseDocs() == 0 && c.salesDocs() == 0);
    }

    /** 四类计数统一从这里取，避免 status 与 importSample 各写一遍 */
    private Counts counts() {
        return new Counts(
                customerService.count(),
                materialService.count(),
                purOrderMapper.selectCount(new QueryWrapper<>()),
                salOrderMapper.selectCount(new QueryWrapper<>()));
    }

    @Transactional(rollbackFor = Exception.class)
    public SampleResult importSample() {
        // 先锁住账套行，让同一租户的导入串行化：并发点导入时，后到的请求会等在这里，
        // 等第一个提交后再读 hasPurchase/hasSales，就不会各建一套单。
        lockTenant();
        LocalDate today = LocalDate.now();

        Long pcs = unit("PCS", "个");
        Long set = unit("SET", "台");
        Long warehouse = warehouse("WH01", "主仓");
        Long supplier = supplier("SUP-001", "宁波恒达阀业有限公司");

        Long cusA = customer("CUS-001", "青岛海川机械有限公司", "200000");
        Long cusB = customer("CUS-002", "烟台精工装备", "100000");
        Long cusC = customer("CUS-003", "潍坊流体设备", "50000");

        // 主单位口径的采购价/售价；minPrice 是限价演示用，低于它下单会被拦
        Long valve = material("V-001", "铜球阀 DN25", "个", pcs, "45", "78", "70", 1, 0);
        Long flange = material("V-002", "不锈钢法兰 DN50", "个", pcs, "28", "52", "48", 1, 0);
        Long oring = material("V-004", "O 型密封圈 φ50", "个", pcs, "1.2", "3.5", null, 1, 730);
        Long gauge = material("V-005", "压力表 0-1.6MPa", "台", set, "65", "120", null, 0, 0);
        Long butterfly = material("V-006", "电动蝶阀 DN80", "台", set, "320", "560", null, 1, 0);

        boolean hasPurchase = purOrderMapper.selectCount(new QueryWrapper<>()) > 0;
        boolean hasSales = salOrderMapper.selectCount(new QueryWrapper<>()) > 0;

        if (!hasPurchase) {
            Long orderId = purchaseOrder(today, supplier, warehouse, List.of(
                    purchaseLine(valve, "200", "45"),
                    purchaseLine(flange, "150", "28"),
                    purchaseLine(oring, "2000", "1.2"),
                    purchaseLine(gauge, "80", "65"),
                    purchaseLine(butterfly, "40", "320")));
            purchaseOrderService.confirm(orderId);

            List<PurOrderItem> items = purchaseOrderService.detail(orderId).getItems();
            Map<Long, Integer> batchById = materialService.listByIds(
                            items.stream().map(PurOrderItem::getMaterialId).distinct().toList())
                    .stream()
                    .filter(m -> m.getBatchManaged() != null)
                    .collect(Collectors.toMap(MdMaterial::getId, MdMaterial::getBatchManaged));
            List<PurchaseReceiptRequest.Item> receiptItems = new ArrayList<>();
            for (PurOrderItem item : items) {
                PurchaseReceiptRequest.Item row = new PurchaseReceiptRequest.Item();
                row.setOrderItemId(item.getId());
                row.setMaterialId(item.getMaterialId());
                row.setQty(item.getQty());
                row.setPrice(item.getPrice());
                if (oring.equals(item.getMaterialId())) {
                    row.setBatchNo("B2401-C09");
                    // 生产日期一年十个月前 + 730 天保质期 ≈ 还剩 30 天，用来演示临期预警
                    row.setProductionDate(today.minusDays(700));
                } else if (Integer.valueOf(1).equals(batchById.get(item.getMaterialId()))) {
                    row.setBatchNo("B" + item.getMaterialCode().replace("-", "") + "-01");
                }
                receiptItems.add(row);
            }
            PurchaseReceiptRequest receipt = new PurchaseReceiptRequest();
            receipt.setOrderId(orderId);
            receipt.setWarehouseId(warehouse);
            receipt.setReceiptDate(today);
            receipt.setItems(receiptItems);
            Long receiptId = purchaseReceiptService.save(receipt);
            purchaseReceiptService.confirm(receiptId);
        }

        if (!hasSales) {
            Long orderId = salesOrder(today, cusA, warehouse, List.of(
                    salesLine(valve, "60", "78"),
                    salesLine(flange, "40", "52"),
                    salesLine(gauge, "10", "120")));
            salesOrderService.confirm(orderId);

            List<SalOrderItem> items = salesOrderService.detail(orderId).getItems();
            Map<Long, Integer> batchById = materialService.listByIds(
                            items.stream().map(SalOrderItem::getMaterialId).distinct().toList())
                    .stream()
                    .filter(m -> m.getBatchManaged() != null)
                    .collect(Collectors.toMap(MdMaterial::getId, MdMaterial::getBatchManaged));
            List<SalesShipmentRequest.Item> shipmentItems = new ArrayList<>();
            for (SalOrderItem item : items) {
                SalesShipmentRequest.Item row = new SalesShipmentRequest.Item();
                row.setOrderItemId(item.getId());
                row.setMaterialId(item.getMaterialId());
                row.setQty(item.getQty());
                row.setPrice(item.getPrice());
                if (Integer.valueOf(1).equals(batchById.get(item.getMaterialId()))) {
                    row.setBatchNo("B" + item.getMaterialCode().replace("-", "") + "-01");
                }
                shipmentItems.add(row);
            }
            SalesShipmentRequest shipment = new SalesShipmentRequest();
            shipment.setOrderId(orderId);
            shipment.setWarehouseId(warehouse);
            shipment.setShipmentDate(today);
            shipment.setItems(shipmentItems);
            Long shipmentId = salesShipmentService.save(shipment);
            salesShipmentService.confirm(shipmentId);
        }

        // cusB、cusC 只建客户不建单：报表"按客户"排行里能看出只做了一家的生意，符合样例定位
        Counts c = counts();
        SampleResult result = new SampleResult(c.customers(), c.materials(), c.purchaseDocs(), c.salesDocs(),
                hasPurchase && hasSales);
        log.info("样例数据就绪：客户 {}、物料 {}、采购单 {}、销售单 {}（跳过建单={}）",
                c.customers(), c.materials(), c.purchaseDocs(), c.salesDocs(), hasPurchase && hasSales);
        return result;
    }

    /** 锁住账套行，让同一租户的导入请求串行，避免并发下重复建单 */
    private void lockTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("导入样例数据需要已认证的租户上下文");
        }
        // 租户可能已被停用/删除但 token 还在有效期内：锁不到行时给业务错误，而不是 500
        List<Long> rows = jdbcTemplate.queryForList(
                "select id from sys_tenant where id = ? for update", Long.class, tenantId);
        if (rows.isEmpty()) {
            throw BizException.of(ErrorCode.TENANT_INVALID);
        }
    }

    // ---------- 主数据：按编码复用 ----------

    private Long unit(String code, String name) {
        MdUnit existing = unitService.getOne(new QueryWrapper<MdUnit>().eq("code", code), false);
        if (existing != null) {
            return existing.getId();
        }
        MdUnit entity = new MdUnit();
        entity.setCode(code);
        entity.setName(name);
        entity.setStatus(1);
        return unitService.saveData(entity);
    }

    private Long warehouse(String code, String name) {
        MdWarehouse existing = warehouseService.getOne(new QueryWrapper<MdWarehouse>().eq("code", code), false);
        if (existing != null) {
            return existing.getId();
        }
        MdWarehouse entity = new MdWarehouse();
        entity.setCode(code);
        entity.setName(name);
        entity.setStatus(1);
        return warehouseService.saveData(entity);
    }

    private Long supplier(String code, String name) {
        MdSupplier existing = supplierService.getOne(new QueryWrapper<MdSupplier>().eq("code", code), false);
        if (existing != null) {
            return existing.getId();
        }
        MdSupplier entity = new MdSupplier();
        entity.setCode(code);
        entity.setName(name);
        entity.setStatus(1);
        return supplierService.saveData(entity);
    }

    private Long customer(String code, String name, String creditLimit) {
        MdCustomer existing = customerService.getOne(new QueryWrapper<MdCustomer>().eq("code", code), false);
        if (existing != null) {
            return existing.getId();
        }
        MdCustomer entity = new MdCustomer();
        entity.setCode(code);
        entity.setName(name);
        entity.setCreditLimit(new BigDecimal(creditLimit));
        entity.setStatus(1);
        return customerService.saveData(entity);
    }

    private Long material(String code, String name, String unitName, Long unitId,
                          String purchasePrice, String salePrice, String minPrice,
                          int batchManaged, int shelfLifeDays) {
        MdMaterial existing = materialService.getOne(new QueryWrapper<MdMaterial>().eq("code", code), false);
        if (existing != null) {
            return existing.getId();
        }
        MdMaterial entity = new MdMaterial();
        entity.setCode(code);
        entity.setName(name);
        entity.setSpec("标准");
        entity.setUnitId(unitId);
        entity.setUnitName(unitName);
        entity.setPurchasePrice(new BigDecimal(purchasePrice));
        entity.setSalePrice(new BigDecimal(salePrice));
        entity.setMinPrice(minPrice == null ? BigDecimal.ZERO : new BigDecimal(minPrice));
        entity.setTaxRate(new BigDecimal("13"));
        entity.setSafetyStock(new BigDecimal("20"));
        entity.setBatchManaged(batchManaged);
        entity.setShelfLifeDays(shelfLifeDays);
        entity.setStatus(1);
        return materialService.saveData(entity);
    }

    // ---------- 单据 ----------

    private PurchaseOrderRequest.Item purchaseLine(Long materialId, String qty, String price) {
        PurchaseOrderRequest.Item item = new PurchaseOrderRequest.Item();
        item.setMaterialId(materialId);
        item.setQty(new BigDecimal(qty));
        item.setPrice(new BigDecimal(price));
        return item;
    }

    private SalesOrderRequest.Item salesLine(Long materialId, String qty, String price) {
        SalesOrderRequest.Item item = new SalesOrderRequest.Item();
        item.setMaterialId(materialId);
        item.setQty(new BigDecimal(qty));
        item.setPrice(new BigDecimal(price));
        return item;
    }

    private Long purchaseOrder(LocalDate today, Long supplierId, Long warehouseId,
                               List<PurchaseOrderRequest.Item> items) {
        PurchaseOrderRequest request = new PurchaseOrderRequest();
        request.setSupplierId(supplierId);
        request.setWarehouseId(warehouseId);
        request.setOrderDate(today);
        request.setRemark("首次使用导入的样例单据");
        request.setItems(items);
        return purchaseOrderService.save(request);
    }

    private Long salesOrder(LocalDate today, Long customerId, Long warehouseId,
                            List<SalesOrderRequest.Item> items) {
        SalesOrderRequest request = new SalesOrderRequest();
        request.setCustomerId(customerId);
        request.setWarehouseId(warehouseId);
        request.setOrderDate(today);
        request.setRemark("首次使用导入的样例单据");
        request.setItems(items);
        return salesOrderService.save(request);
    }
}
