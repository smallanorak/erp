package com.liteerp.finance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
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
        if (amount == null || amount.signum() <= 0) {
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
        arAp.setStatus("OPEN");
        arAp.setBizDate(bizDate == null ? LocalDate.now() : bizDate);
        // MVP 统一 30 天账期，后续可由客户/供应商档案覆盖
        arAp.setDueDate(arAp.getBizDate().plusDays(30));
        arAp.setRemark(remark);
        arApMapper.insert(arAp);
        return arAp;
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
        wrapper.orderByDesc("biz_date").orderByDesc("created_at");
        return PageResult.of(arApMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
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

    /** 应收应付查询条件 */
    @lombok.Data
    @lombok.EqualsAndHashCode(callSuper = true)
    public static class ArApQuery extends PageQuery {
        private String type;
        private String status;
        private Long partnerId;
    }
}