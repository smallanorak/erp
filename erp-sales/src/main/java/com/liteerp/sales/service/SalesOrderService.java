package com.liteerp.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.enums.DocStatus;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
import com.liteerp.common.util.Units;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.mapper.FinArApMapper;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdCustomerMapper;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import com.liteerp.sales.dto.SalesOrderDetail;
import com.liteerp.sales.dto.SalesOrderRequest;
import com.liteerp.sales.entity.SalOrder;
import com.liteerp.sales.entity.SalOrderItem;
import com.liteerp.sales.entity.SalShipment;
import com.liteerp.sales.mapper.SalOrderItemMapper;
import com.liteerp.sales.mapper.SalOrderMapper;
import com.liteerp.sales.mapper.SalShipmentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SalesOrderService {

    private final SalOrderMapper orderMapper;
    private final SalOrderItemMapper itemMapper;
    private final SalShipmentMapper shipmentMapper;
    private final MdCustomerMapper customerMapper;
    private final MdWarehouseMapper warehouseMapper;
    private final MdMaterialMapper materialMapper;
    private final FinArApMapper arApMapper;
    private final DocNoGenerator docNoGenerator;

    /** 客户信用快照：额度、已占用（未结应收）、可用余额。订单页拿它给销售员看。 */
    public record CreditSnapshot(Long customerId, String customerName, BigDecimal creditLimit,
                                 BigDecimal outstanding, BigDecimal available, BigDecimal thisOrder) {
    }

    public CreditSnapshot creditSnapshot(Long customerId, Long orderId) {
        MdCustomer customer = customerMapper.selectById(customerId);
        if (customer == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "客户不存在");
        }
        BigDecimal limit = nvl(customer.getCreditLimit());
        BigDecimal used = outstandingOf(customerId);
        BigDecimal thisOrder = BigDecimal.ZERO;
        if (orderId != null) {
            SalOrder order = orderMapper.selectById(orderId);
            if (order != null) {
                thisOrder = nvl(order.getTotalAmount());
            }
        }
        return new CreditSnapshot(customerId, customer.getName(), limit, used,
                limit.subtract(used).subtract(thisOrder), thisOrder);
    }

    /** 未结应收合计：只算 AR、还有余额、没红冲的。 */
    private BigDecimal outstandingOf(Long customerId) {
        List<FinArAp> rows = arApMapper.selectList(new QueryWrapper<FinArAp>()
                .eq("type", "AR")
                .eq("partner_id", customerId)
                .gt("balance", BigDecimal.ZERO)
                .ne("status", "SETTLED"));
        BigDecimal sum = BigDecimal.ZERO;
        for (FinArAp row : rows) {
            sum = sum.add(nvl(row.getBalance()));
        }
        return sum;
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static boolean hasAuthority(String code) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority authority : auth.getAuthorities()) {
            if (code.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    public PageResult<SalOrder> page(PageQuery query, String status) {
        QueryWrapper<SalOrder> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(status)) {
            wrapper.eq("status", status);
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("customer_name", kw));
        }
        wrapper.orderByDesc("order_date").orderByDesc("created_at");
        return PageResult.of(orderMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public SalesOrderDetail detail(Long id) {
        SalOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "销售订单不存在");
        }
        List<SalOrderItem> items = itemMapper.selectList(
                new QueryWrapper<SalOrderItem>().eq("order_id", id).orderByAsc("id"));
        return new SalesOrderDetail(order, items);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long save(SalesOrderRequest request) {
        MdCustomer customer = customerMapper.selectById(request.getCustomerId());
        if (customer == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "客户不存在");
        }
        MdWarehouse warehouse = request.getWarehouseId() == null ? null
                : warehouseMapper.selectById(request.getWarehouseId());

        SalOrder order;
        boolean isNew = request.getId() == null;
        if (isNew) {
            order = new SalOrder();
            order.setDocNo(docNoGenerator.next("XS", null));
            order.setStatus(DocStatus.DRAFT.name());
        } else {
            order = orderMapper.selectById(request.getId());
            if (order == null || !DocStatus.DRAFT.name().equals(order.getStatus())) {
                throw BizException.of(ErrorCode.SAL_ORDER_STATUS_INVALID, "只有草稿状态可修改");
            }
            itemMapper.delete(new QueryWrapper<SalOrderItem>().eq("order_id", order.getId()));
        }

        order.setCustomerId(customer.getId());
        order.setCustomerName(customer.getName());
        order.setOrderDate(request.getOrderDate() == null ? LocalDate.now() : request.getOrderDate());
        order.setDeliveryDate(request.getDeliveryDate());
        order.setWarehouseId(warehouse == null ? null : warehouse.getId());
        order.setWarehouseName(warehouse == null ? null : warehouse.getName());
        order.setRemark(request.getRemark());

        BigDecimal total = BigDecimal.ZERO;
        List<SalOrderItem> items = new java.util.ArrayList<>();
        for (SalesOrderRequest.Item row : request.getItems()) {
            if (row.getQty() == null || row.getQty().signum() <= 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "销售数量必须大于 0");
            }
            MdMaterial material = materialMapper.selectById(row.getMaterialId());
            if (material == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "物料不存在");
            }
            SalOrderItem item = new SalOrderItem();
            item.setOrderId(order.getId());
            item.setMaterialId(material.getId());
            item.setMaterialCode(material.getCode());
            item.setMaterialName(material.getName());
            item.setUnitName(material.getUnitName());
            // 多单位：录入可以按副单位，落库折算成主单位
            BigDecimal rate = Units.rate(row.getUnit(), material.getUnitName(),
                    material.getAuxUnitName(), material.getAuxRate());
            item.setInputUnit(row.getUnit() != null && !row.getUnit().isBlank()
                    ? row.getUnit() : material.getUnitName());
            item.setInputQty(row.getQty());
            item.setInputRate(rate);
            item.setQty(Units.toMainQty(row.getQty(), rate));
            item.setShippedQty(BigDecimal.ZERO);
            item.setPrice(Units.toMainPrice(row.getPrice(), rate));
            item.setAmount(row.getQty().multiply(row.getPrice()).setScale(2, RoundingMode.HALF_UP));

            // 最低售价闸门：按主单位口径比较，避免"按吨录入"和"按公斤限价"对不上
            BigDecimal floor = nvl(material.getMinPrice());
            if (floor.signum() > 0 && item.getPrice().compareTo(floor) < 0 && !hasAuthority("sal:price-override")) {
                throw BizException.of(ErrorCode.SAL_PRICE_BELOW_FLOOR, String.format(
                        "物料 %s（%s）报价 %s 低于最低售价 %s，需要审批放行",
                        material.getName(), material.getCode(),
                        item.getPrice().stripTrailingZeros().toPlainString(),
                        floor.stripTrailingZeros().toPlainString()));
            }
            item.setRemark(row.getRemark());
            items.add(item);
            total = total.add(item.getAmount());
        }
        order.setTotalAmount(total);

        if (isNew) {
            orderMapper.insert(order);
        } else {
            orderMapper.updateById(order);
        }
        for (SalOrderItem item : items) {
            item.setOrderId(order.getId());
            itemMapper.insert(item);
        }
        return order.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id) {
        SalOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "销售订单不存在");
        }
        if (!DocStatus.DRAFT.name().equals(order.getStatus())) {
            throw BizException.of(ErrorCode.SAL_ORDER_STATUS_INVALID, "只有草稿状态可确认");
        }
        Long count = itemMapper.selectCount(new QueryWrapper<SalOrderItem>().eq("order_id", id));
        if (count == null || count == 0) {
            throw BizException.of(ErrorCode.SAL_ORDER_STATUS_INVALID, "订单没有明细，无法确认");
        }

        // 信用额度闸门：确认即占用。0 表示不设限，老数据保持原行为。
        MdCustomer customer = customerMapper.selectById(order.getCustomerId());
        if (customer != null) {
            BigDecimal limit = nvl(customer.getCreditLimit());
            if (limit.signum() > 0) {
                BigDecimal used = outstandingOf(customer.getId());
                BigDecimal amount = nvl(order.getTotalAmount());
                if (used.add(amount).compareTo(limit) > 0 && !hasAuthority("sal:credit-override")) {
                    throw BizException.of(ErrorCode.SAL_CREDIT_EXCEED, String.format(
                            "客户 %s 信用额度 %s，已占用 %s，本单 %s，超出 %s；需要审批放行",
                            customer.getName(),
                            limit.stripTrailingZeros().toPlainString(),
                            used.stripTrailingZeros().toPlainString(),
                            amount.stripTrailingZeros().toPlainString(),
                            used.add(amount).subtract(limit).stripTrailingZeros().toPlainString()));
                }
            }
        }

        order.setStatus(DocStatus.CONFIRMED.name());
        order.setConfirmedAt(LocalDateTime.now());
        orderMapper.updateById(order);
    }

    @Transactional(rollbackFor = Exception.class)
    public void close(Long id) {
        SalOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "销售订单不存在");
        }
        if (!DocStatus.CONFIRMED.name().equals(order.getStatus())) {
            throw BizException.of(ErrorCode.SAL_ORDER_STATUS_INVALID, "只有已确认的订单可关闭");
        }
        order.setStatus(DocStatus.CLOSED.name());
        orderMapper.updateById(order);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        SalOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "销售订单不存在");
        }
        if (DocStatus.CANCELLED.name().equals(order.getStatus())) {
            return;
        }
        Long shipments = shipmentMapper.selectCount(new QueryWrapper<SalShipment>()
                .eq("order_id", id).eq("status", DocStatus.CONFIRMED.name()));
        if (shipments != null && shipments > 0) {
            throw BizException.of(ErrorCode.SAL_ORDER_STATUS_INVALID, "订单已发生出库，不能作废");
        }
        order.setStatus(DocStatus.CANCELLED.name());
        orderMapper.updateById(order);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SalOrder order = orderMapper.selectById(id);
        if (order == null) {
            return;
        }
        if (!DocStatus.DRAFT.name().equals(order.getStatus())) {
            throw BizException.of(ErrorCode.SAL_ORDER_STATUS_INVALID, "只有草稿可以删除");
        }
        itemMapper.delete(new QueryWrapper<SalOrderItem>().eq("order_id", id));
        orderMapper.deleteById(id);
    }
}