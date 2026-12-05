package com.liteerp.finance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.context.TenantContext;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.finance.entity.FinInvoice;
import com.liteerp.finance.entity.FinInvoiceLink;
import com.liteerp.finance.mapper.FinInvoiceLinkMapper;
import com.liteerp.finance.mapper.FinInvoiceMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 发票台账服务：票—单—款勾稽。
 *
 * <p>核心不是"能开发票"，而是回答三个问题：这票对应哪批货（勾稽）、
 * 还有哪些货没开票（差异清单）、开了票的钱到账没有（与往来账联动）。</p>
 *
 * <p>勾稽采用"金额分摊"模型：一张票可以挂多张单据，一张单据也能被多张票分摊。
 * 只有金额被完全覆盖，单据才算"已开票"——这是现实中合并开票、分批开票的常态。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceService {

    private final FinInvoiceMapper invoiceMapper;
    private final FinInvoiceLinkMapper linkMapper;
    private final JdbcTemplate jdbcTemplate;

    public PageResult<FinInvoice> page(InvoiceQuery query) {
        QueryWrapper<FinInvoice> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getDirection())) {
            wrapper.eq("direction", query.getDirection());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq("status", query.getStatus());
        }
        if (query.getPartnerId() != null) {
            wrapper.eq("partner_id", query.getPartnerId());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("invoice_no", kw).or().like("partner_name", kw));
        }
        if (StringUtils.hasText(query.getStartDate())) {
            wrapper.ge("invoice_date", query.getStartDate());
        }
        if (StringUtils.hasText(query.getEndDate())) {
            wrapper.le("invoice_date", query.getEndDate());
        }
        wrapper.orderByDesc("invoice_date").orderByDesc("created_at");
        return PageResult.of(invoiceMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public Map<String, Object> detail(Long id) {
        FinInvoice invoice = invoiceMapper.selectById(id);
        if (invoice == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "发票不存在");
        }
        List<FinInvoiceLink> links = linkMapper.selectList(
                new QueryWrapper<FinInvoiceLink>().eq("invoice_id", id).orderByAsc("id"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("invoice", invoice);
        result.put("links", links);
        result.put("remaining", nvl(invoice.getTotalAmount()).subtract(nvl(invoice.getMatchedAmount())));
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long save(InvoiceRequest request) {
        if (!StringUtils.hasText(request.getInvoiceNo())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "发票号码不能为空");
        }
        if (!"IN".equals(request.getDirection()) && !"OUT".equals(request.getDirection())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "发票方向只能是 IN（进项）或 OUT（销项）");
        }
        BigDecimal total = nvl(request.getTotalAmount());
        if (total.signum() <= 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "价税合计必须大于 0");
        }

        FinInvoice entity;
        boolean isNew = request.getId() == null;
        if (isNew) {
            // 同一张票不能登记两次，否则进项会重复抵扣、销项会重复统计
            Long exists = invoiceMapper.selectCount(new QueryWrapper<FinInvoice>()
                    .eq("invoice_no", request.getInvoiceNo().trim()));
            if (exists != null && exists > 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "发票号码 " + request.getInvoiceNo() + " 已登记");
            }
            entity = new FinInvoice();
            entity.setMatchedAmount(BigDecimal.ZERO);
            entity.setStatus("UNMATCHED");
        } else {
            entity = invoiceMapper.selectById(request.getId());
            if (entity == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "发票不存在");
            }
            if (nvl(entity.getMatchedAmount()).signum() > 0) {
                throw BizException.of(ErrorCode.FIN_INVOICE_STATUS_INVALID, "已勾稽的发票不能修改，请先取消勾稽");
            }
        }

        entity.setDirection(request.getDirection());
        entity.setInvoiceType(StringUtils.hasText(request.getInvoiceType()) ? request.getInvoiceType() : "SPECIAL");
        entity.setInvoiceNo(request.getInvoiceNo().trim());
        entity.setInvoiceCode(request.getInvoiceCode());
        entity.setPartnerType("IN".equals(request.getDirection()) ? "SUPPLIER" : "CUSTOMER");
        entity.setPartnerId(request.getPartnerId());
        entity.setPartnerName(request.getPartnerName());
        entity.setInvoiceDate(request.getInvoiceDate() == null ? LocalDate.now() : request.getInvoiceDate());
        entity.setTaxRate(nvl(request.getTaxRate()));
        BigDecimal taxAmount = nvl(request.getTaxAmount());
        BigDecimal exTax = request.getAmountExTax() == null
                ? total.subtract(taxAmount) : request.getAmountExTax();
        entity.setAmountExTax(exTax);
        entity.setTaxAmount(total.subtract(exTax));
        entity.setTotalAmount(total);
        entity.setRemark(request.getRemark());

        if (isNew) {
            invoiceMapper.insert(entity);
        } else {
            invoiceMapper.updateById(entity);
        }
        return entity.getId();
    }

    /**
     * 勾稽：把发票金额摊到若干单据上。
     *
     * <p>校验两件事——发票剩余可勾金额够不够、单据本身有没有被超额开票。
     * 两处都要拦，否则会出现"票比货多"（虚开风险）或"货比票多"（漏票）。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void match(MatchRequest request) {
        FinInvoice invoice = invoiceMapper.selectById(request.getInvoiceId());
        if (invoice == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "发票不存在");
        }
        if (request.getLinks() == null || request.getLinks().isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "请选择要勾稽的单据");
        }

        BigDecimal already = jdbcTemplate.queryForObject(
                "select coalesce(sum(amount),0) from fin_invoice_link where tenant_id = ? and invoice_id = ? and deleted = 0",
                BigDecimal.class, TenantContext.getTenantId(), invoice.getId());
        BigDecimal used = already == null ? BigDecimal.ZERO : already;
        BigDecimal remaining = nvl(invoice.getTotalAmount()).subtract(used);

        BigDecimal adding = BigDecimal.ZERO;
        for (MatchRequest.Link link : request.getLinks()) {
            if (link.getAmount() == null || link.getAmount().signum() <= 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "勾稽金额必须大于 0");
            }
            BigDecimal sourceMatched = jdbcTemplate.queryForObject("""
                    select coalesce(sum(amount),0) from fin_invoice_link
                    where tenant_id = ? and source_type = ? and source_id = ? and deleted = 0
                    """, BigDecimal.class, TenantContext.getTenantId(), link.getSourceType(), link.getSourceId());
            BigDecimal sourceTotal = sourceTotal(link.getSourceType(), link.getSourceId());
            BigDecimal canMatch = sourceTotal.subtract(sourceMatched == null ? BigDecimal.ZERO : sourceMatched);
            if (link.getAmount().compareTo(canMatch) > 0) {
                throw BizException.of(ErrorCode.FIN_INVOICE_AMOUNT_EXCEED,
                        String.format("单据 %s 剩余可勾稽金额 %s，本次填写 %s",
                                link.getSourceNo() == null ? link.getSourceId() : link.getSourceNo(),
                                canMatch.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                                link.getAmount().toPlainString()));
            }
            adding = adding.add(link.getAmount());
        }
        if (adding.compareTo(remaining) > 0) {
            throw BizException.of(ErrorCode.FIN_INVOICE_AMOUNT_EXCEED,
                    "本次勾稽金额 " + adding.toPlainString() + " 超过发票剩余可勾稽金额 " + remaining.toPlainString());
        }

        for (MatchRequest.Link link : request.getLinks()) {
            FinInvoiceLink entity = new FinInvoiceLink();
            entity.setInvoiceId(invoice.getId());
            entity.setSourceType(link.getSourceType());
            entity.setSourceId(link.getSourceId());
            entity.setSourceNo(link.getSourceNo());
            entity.setAmount(link.getAmount());
            linkMapper.insert(entity);
        }

        BigDecimal newMatched = used.add(adding);
        invoice.setMatchedAmount(newMatched);
        invoice.setStatus(newMatched.compareTo(nvl(invoice.getTotalAmount())) >= 0 ? "MATCHED" : "PARTIAL");
        invoiceMapper.updateById(invoice);
        log.info("发票勾稽 invoiceNo={} 本次={} 累计={}", invoice.getInvoiceNo(), adding, newMatched);
    }

    @Transactional(rollbackFor = Exception.class)
    public void unmatch(Long linkId) {
        FinInvoiceLink link = linkMapper.selectById(linkId);
        if (link == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "勾稽记录不存在");
        }
        linkMapper.deleteById(linkId);
        FinInvoice invoice = invoiceMapper.selectById(link.getInvoiceId());
        if (invoice != null) {
            BigDecimal sum = jdbcTemplate.queryForObject(
                    "select coalesce(sum(amount),0) from fin_invoice_link where tenant_id = ? and invoice_id = ? and deleted = 0",
                    BigDecimal.class, TenantContext.getTenantId(), invoice.getId());
            BigDecimal matched = sum == null ? BigDecimal.ZERO : sum;
            invoice.setMatchedAmount(matched);
            invoice.setStatus(matched.signum() == 0 ? "UNMATCHED"
                    : matched.compareTo(nvl(invoice.getTotalAmount())) >= 0 ? "MATCHED" : "PARTIAL");
            invoiceMapper.updateById(invoice);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        FinInvoice invoice = invoiceMapper.selectById(id);
        if (invoice == null) {
            return;
        }
        if (nvl(invoice.getMatchedAmount()).signum() > 0) {
            throw BizException.of(ErrorCode.FIN_INVOICE_STATUS_INVALID, "已勾稽的发票不能删除，请先取消勾稽");
        }
        invoiceMapper.deleteById(id);
    }

    /**
     * 推荐可勾稽单据：同往来单位、方向匹配、还有未开票金额。
     */
    public List<Map<String, Object>> candidates(Long invoiceId) {
        FinInvoice invoice = invoiceMapper.selectById(invoiceId);
        if (invoice == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "发票不存在");
        }
        boolean inbound = "IN".equals(invoice.getDirection());
        String sql = inbound ? """
                select r.id, 'PUR_RECEIPT' as sourceType, r.doc_no as sourceNo, r.receipt_date as bizDate,
                       r.total_amount as totalAmount,
                       coalesce((select sum(l.amount) from fin_invoice_link l
                                 where l.tenant_id = r.tenant_id and l.source_type = 'PUR_RECEIPT'
                                   and l.source_id = r.id and l.deleted = 0), 0) as matchedAmount
                from pur_receipt r
                where r.tenant_id = ? and r.status = 'CONFIRMED' and r.deleted = 0 and r.supplier_id = ?
                order by r.receipt_date desc
                """ : """
                select s.id, 'SAL_SHIPMENT' as sourceType, s.doc_no as sourceNo, s.shipment_date as bizDate,
                       s.total_amount as totalAmount,
                       coalesce((select sum(l.amount) from fin_invoice_link l
                                 where l.tenant_id = s.tenant_id and l.source_type = 'SAL_SHIPMENT'
                                   and l.source_id = s.id and l.deleted = 0), 0) as matchedAmount
                from sal_shipment s
                where s.tenant_id = ? and s.status = 'CONFIRMED' and s.deleted = 0 and s.customer_id = ?
                order by s.shipment_date desc
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql,
                TenantContext.getTenantId(), invoice.getPartnerId());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            BigDecimal total = toDecimal(row.get("totalAmount"));
            BigDecimal matched = toDecimal(row.get("matchedAmount"));
            BigDecimal remain = total.subtract(matched);
            if (remain.signum() > 0) {
                Map<String, Object> item = new LinkedHashMap<>(row);
                item.put("remainAmount", remain);
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 差异清单：还有多少货没开票、还有多少票没对单。
     */
    public Map<String, Object> discrepancies() {
        Long tenantId = TenantContext.getTenantId();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("uninvoicedReceipts", jdbcTemplate.queryForList("""
                select r.doc_no as docNo, r.supplier_name as partnerName, r.receipt_date as bizDate,
                       r.total_amount as totalAmount,
                       r.total_amount - coalesce((select sum(l.amount) from fin_invoice_link l
                           where l.tenant_id = r.tenant_id and l.source_type = 'PUR_RECEIPT'
                             and l.source_id = r.id and l.deleted = 0), 0) as remainAmount
                from pur_receipt r
                where r.tenant_id = ? and r.status = 'CONFIRMED' and r.deleted = 0
                  and r.total_amount > coalesce((select sum(l.amount) from fin_invoice_link l
                      where l.tenant_id = r.tenant_id and l.source_type = 'PUR_RECEIPT'
                        and l.source_id = r.id and l.deleted = 0), 0)
                order by r.receipt_date desc limit 200
                """, tenantId));
        result.put("uninvoicedShipments", jdbcTemplate.queryForList("""
                select s.doc_no as docNo, s.customer_name as partnerName, s.shipment_date as bizDate,
                       s.total_amount as totalAmount,
                       s.total_amount - coalesce((select sum(l.amount) from fin_invoice_link l
                           where l.tenant_id = s.tenant_id and l.source_type = 'SAL_SHIPMENT'
                             and l.source_id = s.id and l.deleted = 0), 0) as remainAmount
                from sal_shipment s
                where s.tenant_id = ? and s.status = 'CONFIRMED' and s.deleted = 0
                  and s.total_amount > coalesce((select sum(l.amount) from fin_invoice_link l
                      where l.tenant_id = s.tenant_id and l.source_type = 'SAL_SHIPMENT'
                        and l.source_id = s.id and l.deleted = 0), 0)
                order by s.shipment_date desc limit 200
                """, tenantId));
        result.put("unmatchedInvoices", jdbcTemplate.queryForList("""
                select invoice_no as invoiceNo, direction, partner_name as partnerName,
                       invoice_date as invoiceDate, total_amount as totalAmount,
                       matched_amount as matchedAmount, status
                from fin_invoice
                where tenant_id = ? and status <> 'MATCHED' and deleted = 0
                order by invoice_date desc limit 200
                """, tenantId));
        result.put("summary", jdbcTemplate.queryForMap("""
                select
                  coalesce(sum(case when direction = 'IN' then total_amount else 0 end), 0) as inputTotal,
                  coalesce(sum(case when direction = 'OUT' then total_amount else 0 end), 0) as outputTotal,
                  coalesce(sum(case when direction = 'IN' then tax_amount else 0 end), 0) as inputTax,
                  coalesce(sum(case when direction = 'OUT' then tax_amount else 0 end), 0) as outputTax
                from fin_invoice where tenant_id = ? and deleted = 0
                """, tenantId));
        return result;
    }

    private BigDecimal sourceTotal(String sourceType, Long sourceId) {
        String table = switch (sourceType == null ? "" : sourceType) {
            case "PUR_RECEIPT" -> "pur_receipt";
            case "SAL_SHIPMENT" -> "sal_shipment";
            case "PUR_RETURN" -> "pur_return";
            case "SAL_RETURN" -> "sal_return";
            default -> null;
        };
        if (table == null) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "不支持的勾稽单据类型：" + sourceType);
        }
        BigDecimal total = jdbcTemplate.queryForObject(
                "select coalesce(total_amount,0) from " + table + " where tenant_id = ? and id = ? and deleted = 0",
                BigDecimal.class, TenantContext.getTenantId(), sourceId);
        if (total == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "勾稽单据不存在：" + sourceId);
        }
        return total;
    }

    private BigDecimal toDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal bd ? bd : new BigDecimal(value.toString());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    @Data
    public static class InvoiceQuery extends PageQuery {
        private String direction;
        private String status;
        private Long partnerId;
        private String startDate;
        private String endDate;
    }

    @Data
    public static class InvoiceRequest {
        private Long id;
        private String direction;
        private String invoiceType;
        private String invoiceNo;
        private String invoiceCode;
        private Long partnerId;
        private String partnerName;
        private LocalDate invoiceDate;
        private BigDecimal amountExTax;
        private BigDecimal taxRate;
        private BigDecimal taxAmount;
        private BigDecimal totalAmount;
        private String remark;
    }

    @Data
    public static class MatchRequest {
        private Long invoiceId;
        private List<Link> links;

        @Data
        public static class Link {
            private String sourceType;
            private Long sourceId;
            private String sourceNo;
            private BigDecimal amount;
        }
    }
}