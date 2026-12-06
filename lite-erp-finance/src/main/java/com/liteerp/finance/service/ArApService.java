package com.liteerp.finance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
import com.liteerp.common.util.Sorts;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.mapper.FinArApMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 应收应付台账服务。
 *
 * <p>设计要点：台账只由业务单据产生（采购入库→应付，销售出库→应收），
 * 不允许手工凭空建账，避免"业务与财务两张皮"。</p>
 */
@Service
@RequiredArgsConstructor
public class ArApService {

    /** 台账列表可排序字段白名单：前端字段名 → 数据库列名 */
    private static final Map<String, String> SORTABLE = Map.of(
            "docNo", "doc_no",
            "bizDate", "biz_date",
            "dueDate", "due_date",
            "amount", "amount",
            "balance", "balance");

    private final FinArApMapper arApMapper;
    private final DocNoGenerator docNoGenerator;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 由业务单据生成一笔往来。
     *
     * @param type       AR / AP
     * @param partnerType CUSTOMER / SUPPLIER
     */
    public FinArAp create(String type, String partnerType, Long partnerId, String partnerName,
                          String sourceType, Long sourceId, String sourceNo,
                          BigDecimal amount, LocalDate bizDate, String remark) {
        return create(type, partnerType, partnerId, partnerName, sourceType, sourceId, sourceNo,
                amount, bizDate, remark, null, null, true);
    }

    /**
     * 生成往来账，支持价税分离与红字（负金额）。
     *
     * <p>退货产生的是红字往来：金额为负、余额为负，汇总时自然抵减原应付/应收。
     * 不采用"冲减原单余额"的做法，是因为前者能被逐笔追溯（这张退货单抵了多少），
     * 后者会把原单金额改小，账上就再也说不出"当初记了多少"。</p>
     */
    public FinArAp create(String type, String partnerType, Long partnerId, String partnerName,
                          String sourceType, Long sourceId, String sourceNo,
                          BigDecimal amount, LocalDate bizDate, String remark,
                          BigDecimal amountExTax, BigDecimal taxAmount, boolean positiveOnly) {
        if (amount == null || amount.signum() == 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "往来金额不能为 0");
        }
        if (positiveOnly && amount.signum() < 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "往来金额必须大于 0");
        }
        FinArAp arAp = new FinArAp();
        arAp.setDocNo(docNoGenerator.next(type, null));
        arAp.setType(type);
        arAp.setPartnerType(partnerType);
        arAp.setPartnerId(partnerId);
        arAp.setPartnerName(partnerName);
        arAp.setSourceType(sourceType);
        arAp.setSourceId(sourceId);
        arAp.setSourceNo(sourceNo);
        arAp.setAmount(amount);
        arAp.setSettledAmount(BigDecimal.ZERO);
        arAp.setBalance(amount);
        arAp.setAmountExTax(amountExTax);
        arAp.setTaxAmount(taxAmount);
        arAp.setStatus("OPEN");
        arAp.setBizDate(bizDate == null ? LocalDate.now() : bizDate);
        // MVP 统一 30 天账期，后续可由客户/供应商档案覆盖
        arAp.setDueDate(arAp.getBizDate().plusDays(30));
        arAp.setRemark(remark);
        arApMapper.insert(arAp);
        return arAp;
    }

    /**
     * 退货专用：生成红字往来账（金额为负）。
     */
    public FinArAp createCredit(String type, String partnerType, Long partnerId, String partnerName,
                                String sourceType, Long sourceId, String sourceNo,
                                BigDecimal positiveAmount, LocalDate bizDate, String remark) {
        BigDecimal negative = positiveAmount == null ? BigDecimal.ZERO : positiveAmount.negate();
        return create(type, partnerType, partnerId, partnerName, sourceType, sourceId, sourceNo,
                negative, bizDate, remark, null, null, false);
    }

    /**
     * 红冲某张业务单据产生的往来账。
     *
     * <p>约束：只有"完全未核销"的台账才允许红冲。已核销意味着钱已经动过，
     * 必须先把收款/付款单反核销，再红冲，否则会出现"账没了但钱还在"的黑洞。</p>
     *
     * <p>红冲后置 REVERSED 并把余额清零，而不是物理删除：
     * 原始金额要留着，否则审计时无法解释"这笔 2850 去哪了"。</p>
     */
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public int reverseBySource(String sourceType, Long sourceId) {
        List<FinArAp> items = arApMapper.selectList(new QueryWrapper<FinArAp>()
                .eq("source_type", sourceType)
                .eq("source_id", sourceId));
        int count = 0;
        for (FinArAp item : items) {
            if ("REVERSED".equals(item.getStatus())) {
                continue;
            }
            BigDecimal settled = item.getSettledAmount() == null ? BigDecimal.ZERO : item.getSettledAmount();
            if (settled.signum() > 0) {
                throw BizException.of(ErrorCode.FIN_ACCOUNT_SETTLED_CANNOT_REVERSE,
                        String.format("往来账 %s 已核销 %s，请先反核销对应收付款单再红冲",
                                item.getDocNo(), settled.stripTrailingZeros().toPlainString()));
            }
            item.setStatus("REVERSED");
            item.setBalance(BigDecimal.ZERO);
            item.setRemark((item.getRemark() == null ? "" : item.getRemark() + "；") + "来源单据已红冲");
            arApMapper.updateById(item);
            count++;
        }
        return count;
    }

    public PageResult<FinArAp> page(ArApQuery query) {
        QueryWrapper<FinArAp> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getType())) {
            wrapper.eq("type", query.getType());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq("status", query.getStatus());
        }
        if (query.getPartnerId() != null) {
            wrapper.eq("partner_id", query.getPartnerId());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("partner_name", kw).or().like("source_no", kw));
        }
        Sorts.apply(wrapper, query, SORTABLE);
        wrapper.orderByDesc("biz_date").orderByDesc("created_at");
        return PageResult.of(arApMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    /**
     * 台账导出（不分页，上限 5 万行）。
     */
    public List<List<Object>> exportRows(ArApQuery query) {
        QueryWrapper<FinArAp> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getType())) {
            wrapper.eq("type", query.getType());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq("status", query.getStatus());
        }
        if (query.getPartnerId() != null) {
            wrapper.eq("partner_id", query.getPartnerId());
        }
        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("partner_name", kw).or().like("source_no", kw));
        }
        wrapper.orderByDesc("biz_date").orderByDesc("created_at").last("limit 50000");
        List<FinArAp> list = arApMapper.selectList(wrapper);
        List<List<Object>> rows = new java.util.ArrayList<>();
        for (FinArAp item : list) {
            rows.add(java.util.Arrays.asList(
                    item.getDocNo(), item.getType(), item.getPartnerName(), item.getSourceNo(),
                    item.getAmount() == null ? "" : item.getAmount(),
                    item.getAmountExTax() == null ? "" : item.getAmountExTax(),
                    item.getTaxAmount() == null ? "" : item.getTaxAmount(),
                    item.getSettledAmount() == null ? "" : item.getSettledAmount(),
                    item.getBalance() == null ? "" : item.getBalance(),
                    item.getStatus(),
                    item.getBizDate() == null ? "" : item.getBizDate().toString(),
                    item.getDueDate() == null ? "" : item.getDueDate().toString()));
        }
        return rows;
    }

    /**
     * 按往来单位汇总未结余额，用于"这个客户还欠我多少"这种最朴素的问题。
     */
    public List<Map<String, Object>> summaryByPartner(String type) {
        Long tenantId = com.liteerp.common.context.TenantContext.getTenantId();
        return jdbcTemplate.queryForList("""
                select partner_id, partner_name, partner_type,
                       sum(amount) as total_amount,
                       sum(settled_amount) as settled_amount,
                       sum(balance) as balance
                from fin_ar_ap
                where deleted = 0 and tenant_id = ? and type = ? and status <> 'SETTLED'
                group by partner_id, partner_name, partner_type
                having sum(balance) > 0
                order by sum(balance) desc
                """, tenantId == null ? 0L : tenantId, type);
    }

    public List<FinArAp> openItems(Long partnerId, String type) {
        QueryWrapper<FinArAp> wrapper = new QueryWrapper<>();
        wrapper.eq("partner_id", partnerId)
                .eq("type", type)
                .ne("status", "SETTLED")
                .orderByAsc("biz_date");
        return arApMapper.selectList(wrapper);
    }

    /**
     * 账龄分档：按业务日期距今天数，把未结余额归入 30 天内 / 31-60 / 61-90 / 90+ 四档。
     *
     * <p>口径说明：这里按「单据发生日」算账龄，不按到期日——到期日只是承诺付款的时点，
     * 而老板问的是「这笔钱压了多久」。到期日留作后续超期预警使用。</p>
     */
    public List<Map<String, Object>> aging(String type) {
        Long tenantId = com.liteerp.common.context.TenantContext.getTenantId();
        List<FinArAp> open = arApMapper.selectList(new QueryWrapper<FinArAp>()
                .eq("tenant_id", tenantId)
                .eq("type", type)
                .ne("status", "SETTLED"));

        BigDecimal[] buckets = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        String[] labels = {"30 天内", "31-60 天", "61-90 天", "90 天以上"};
        for (FinArAp a : open) {
            BigDecimal balance = a.getBalance() == null ? BigDecimal.ZERO : a.getBalance();
            long days = a.getBizDate() == null ? 0
                    : java.time.temporal.ChronoUnit.DAYS.between(a.getBizDate(), LocalDate.now());
            int idx = days <= 30 ? 0 : days <= 60 ? 1 : days <= 90 ? 2 : 3;
            buckets[idx] = buckets[idx].add(balance);
        }
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Map<String, Object> row = new java.util.HashMap<>();
            row.put("label", labels[i]);
            row.put("balance", buckets[i]);
            result.add(row);
        }
        return result;
    }

    /** 应收应付查询条件 */
    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    public static class ArApQuery extends PageQuery {
        private String type;
        private String status;
        private Long partnerId;
    }
}