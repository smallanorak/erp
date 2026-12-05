package com.liteerp.sales;

import com.liteerp.common.context.TenantContext;
import com.liteerp.common.enums.BizType;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.mapper.FinArApMapper;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdCustomerMapper;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import com.liteerp.sales.dto.SalesOrderRequest;
import com.liteerp.sales.service.SalesOrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * 两道闸门：最低售价、信用额度。
 *
 * <p>审查报告里「信用额度不生效」的证据是全仓 grep 只有两处主数据读写。
 * 这个类把"额度真的拦得住"和"拦错了人能放行"都写成断言，
 * 否则下次重构又把闸门删了，只有客户赖账那天才会发现。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SalesGuardTest {

    private static final long TENANT = 1L;

    @Autowired
    private SalesOrderService orderService;
    @Autowired
    private MdCustomerMapper customerMapper;
    @Autowired
    private MdMaterialMapper materialMapper;
    @Autowired
    private MdWarehouseMapper warehouseMapper;
    @Autowired
    private FinArApMapper arApMapper;

    private Long warehouseId;
    private Long materialId;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT, 7001L, "admin");

        MdWarehouse warehouse = new MdWarehouse();
        warehouse.setCode("SG-WH-" + System.nanoTime());
        warehouse.setName("闸门测试仓");
        warehouse.setStatus(1);
        warehouseMapper.insert(warehouse);
        warehouseId = warehouse.getId();

        MdMaterial material = new MdMaterial();
        material.setCode("SG-M-" + System.nanoTime());
        material.setName("闸门测试物料");
        material.setUnitName("个");
        material.setPurchasePrice(new BigDecimal("6"));
        material.setSalePrice(new BigDecimal("12"));
        material.setMinPrice(new BigDecimal("10"));
        material.setBatchManaged(0);
        material.setStatus(1);
        materialMapper.insert(material);
        materialId = material.getId();

        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private void loginWith(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "tester", "n/a",
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList()));
    }

    private Long newCustomer(String creditLimit) {
        MdCustomer customer = new MdCustomer();
        customer.setCode("SG-C-" + System.nanoTime());
        customer.setName("闸门测试客户");
        customer.setCreditLimit(creditLimit == null ? null : new BigDecimal(creditLimit));
        customer.setStatus(1);
        customerMapper.insert(customer);
        return customer.getId();
    }

    private Long saveOrder(Long customerId, String price) {
        SalesOrderRequest request = new SalesOrderRequest();
        request.setCustomerId(customerId);
        request.setWarehouseId(warehouseId);
        request.setOrderDate(LocalDate.now());
        SalesOrderRequest.Item item = new SalesOrderRequest.Item();
        item.setMaterialId(materialId);
        item.setQty(new BigDecimal("100"));
        item.setPrice(new BigDecimal(price));
        request.setItems(List.of(item));
        return orderService.save(request);
    }

    @Test
    @DisplayName("报价低于最低售价：拦下，并说清差多少")
    void belowFloorPriceIsRejected() {
        Long customerId = newCustomer(null);
        Throwable thrown = catchThrowable(() -> saveOrder(customerId, "8"));
        assertThat(thrown).isInstanceOf(BizException.class).hasMessageContaining("最低售价");
        assertThat(((BizException) thrown).getCode()).isEqualTo(ErrorCode.SAL_PRICE_BELOW_FLOOR.getCode());
    }

    @Test
    @DisplayName("刚好等于最低售价：放行（边界不能误伤）")
    void equalFloorPricePasses() {
        Long customerId = newCustomer(null);
        Long orderId = saveOrder(customerId, "10");
        assertThat(orderId).isNotNull();
    }

    @Test
    @DisplayName("有放行权限的人可以低于最低售价下单")
    void overridePermissionAllowsLowPrice() {
        loginWith("sal:order", "sal:price-override");
        Long customerId = newCustomer(null);
        Long orderId = saveOrder(customerId, "8");
        assertThat(orderId).isNotNull();
    }

    @Test
    @DisplayName("信用额度不足：确认时拦下，并把额度、占用、超额都写进提示")
    void creditLimitBlocksConfirm() {
        Long customerId = newCustomer("1000");
        Long orderId = saveOrder(customerId, "12");   // 100 × 12 = 1200 > 1000
        assertThatThrownBy(() -> orderService.confirm(orderId))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("信用额度")
                .hasMessageContaining("1000")
                .hasMessageContaining("1200");
    }

    @Test
    @DisplayName("额度充足：正常确认")
    void creditLimitAllowsConfirm() {
        Long customerId = newCustomer("5000");
        Long orderId = saveOrder(customerId, "12");
        orderService.confirm(orderId);
        assertThat(orderService.detail(orderId).getOrder().getStatus()).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("已有应收占用额度：新单确认时把旧账一起算进去")
    void outstandingArCountsTowardLimit() {
        Long customerId = newCustomer("1000");
        FinArAp ar = new FinArAp();
        ar.setDocNo("AR-T-" + System.nanoTime());
        ar.setType("AR");
        ar.setPartnerType("CUSTOMER");
        ar.setPartnerId(customerId);
        ar.setPartnerName("闸门测试客户");
        ar.setSourceType("SAL_SHIPMENT");
        ar.setSourceId(1L);
        ar.setAmount(new BigDecimal("900"));
        ar.setSettledAmount(BigDecimal.ZERO);
        ar.setBalance(new BigDecimal("900"));
        ar.setStatus("OPEN");
        ar.setBizDate(LocalDate.now());
        arApMapper.insert(ar);

        SalesOrderService.CreditSnapshot snapshot = orderService.creditSnapshot(customerId, null);
        assertThat(snapshot.outstanding()).isEqualByComparingTo("900");
        assertThat(snapshot.available()).isEqualByComparingTo("100");

        Long orderId = saveOrder(customerId, "12");   // 1200，加上 900 已占用 → 超
        assertThatThrownBy(() -> orderService.confirm(orderId))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已占用 900");
    }

    @Test
    @DisplayName("有信用放行权限的人可以超额确认")
    void overridePermissionAllowsOverLimit() {
        loginWith("sal:order", "sal:credit-override");
        Long customerId = newCustomer("1000");
        Long orderId = saveOrder(customerId, "12");
        orderService.confirm(orderId);
        assertThat(orderService.detail(orderId).getOrder().getStatus()).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("额度为 0 或空：视为不设限，老数据行为不变")
    void zeroLimitMeansUnlimited() {
        Long byZero = newCustomer("0");
        Long byNull = newCustomer(null);
        for (Long customerId : List.of(byZero, byNull)) {
            Long orderId = saveOrder(customerId, "12");
            orderService.confirm(orderId);
            assertThat(orderService.detail(orderId).getOrder().getStatus()).isEqualTo("CONFIRMED");
        }
    }
}