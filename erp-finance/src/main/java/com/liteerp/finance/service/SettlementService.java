package com.liteerp.finance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.liteerp.common.api.PageQuery;
import com.liteerp.common.api.PageResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
import com.liteerp.finance.dto.SettlementRequest;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.entity.FinSettlement;
import com.liteerp.finance.entity.FinSettlementItem;
import com.liteerp.finance.mapper.FinArApMapper;
import com.liteerp.finance.mapper.FinSettlementItemMapper;
import com.liteerp.finance.mapper.FinSettlementMapper;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.entity.MdSupplier;
import com.liteerp.masterdata.mapper.MdCustomerMapper;
import com.liteerp.masterdata.mapper.MdSupplierMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 收付款与核销。
 *
 * <p>核销是唯一会改动应收应付余额的入口，必须：</p>
 * <ol>
 *   <li>对每一笔台账 {@code select ... for update} 锁行；</li>
 *   <li>校验核销金额不超过未结余额；</li>
 *   <li>整单要么全成功要么全回滚。</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class SettlementService {

    private final FinSettlementMapper settlementMapper;
    private final FinSettlementItemMapper settlementItemMapper;
    private final FinArApMapper arApMapper;
    private final MdCustomerMapper customerMapper;
    private final MdSupplierMapper supplierMapper;
    private final DocNoGenerator docNoGenerator;

    @Transactional(rollbackFor = Exception.class)
    public Long settle(SettlementRequest request) {
        boolean receipt = "RECEIPT".equals(request.getType());
        String partnerName = resolvePartnerName(request.getPartnerType(), request.getPartnerId());
        String expectedType = receipt ? "AR" : "AP";
        // 收款只能核销客户应收，付款只能核销供应商应付
        if (receipt && !"CUSTOMER".equals(request.getPartnerType())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "收款单的往来单位必须是客户");
        }
        if (!receipt && !"SUPPLIER".equals(request.getPartnerType())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "付款单的往来单位必须是供应商");
        }

        BigDecimal total = BigDecimal.ZERO;
        for (SettlementRequest.Item item : request.getItems()) {
            if (item.getAmount() == null || item.getAmount().signum() <= 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "核销金额必须大于 0");
            }
            total = total.add(item.getAmount());
        }

        FinSettlement settlement = new FinSettlement();
        settlement.setDocNo(docNoGenerator.next(receipt ? "SK" : "FK", null));
        settlement.setType(request.getType());
        settlement.setPartnerType(request.getPartnerType());
        settlement.setPartnerId(request.getPartnerId());
        settlement.setPartnerName(partnerName);
        settlement.setAmount(total);
        settlement.setMethod(request.getMethod());
        settlement.setSettleDate(request.getSettleDate() == null ? LocalDate.now() : request.getSettleDate());
        settlement.setStatus("CONFIRMED");
        settlement.setRemark(request.getRemark());
        settlementMapper.insert(settlement);

        for (SettlementRequest.Item item : request.getItems()) {
            writeOff(settlement.getId(), item, expectedType);
        }
        return settlement.getId();
    }

    private void writeOff(Long settlementId, SettlementRequest.Item item, String expectedType) {
        FinArAp arAp = arApMapper.selectForUpdate(item.getArApId());
        if (arAp == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "待核销单据不存在");
        }
        if (!expectedType.equals(arAp.getType())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "只能核销同类型的应收应付单据");
        }
        // 已红冲的往来账余额已清零，再往里核销等于给一笔不存在的账收钱
        if ("REVERSED".equals(arAp.getStatus())) {
            throw BizException.of(ErrorCode.FIN_ACCOUNT_REVERSED_CANNOT_SETTLE,
                    "往来账 " + arAp.getDocNo() + " 已红冲，不能核销");
        }
        if ("SETTLED".equals(arAp.getStatus())) {
            throw BizException.of(ErrorCode.FIN_ACCOUNT_STATUS_INVALID, "该单据已结清，无需核销");
        }
        BigDecimal balance = arAp.getBalance() == null ? BigDecimal.ZERO : arAp.getBalance();
        if (item.getAmount().compareTo(balance) > 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR,
                    "核销金额不能超过未结余额 " + balance.toPlainString());
        }

        BigDecimal settled = (arAp.getSettledAmount() == null ? BigDecimal.ZERO : arAp.getSettledAmount())
                .add(item.getAmount());
        BigDecimal newBalance = arAp.getAmount().subtract(settled);
        arAp.setSettledAmount(settled);
        arAp.setBalance(newBalance);
        arAp.setStatus(newBalance.signum() == 0 ? "SETTLED" : "PARTIAL");
        arApMapper.updateById(arAp);

        FinSettlementItem link = new FinSettlementItem();
        link.setSettlementId(settlementId);
        link.setArApId(arAp.getId());
        link.setAmount(item.getAmount());
        settlementItemMapper.insert(link);
    }

    /**
     * 反核销：撤销一张收付款单的全部核销，把往来账余额还原。
     *
     * <p>为什么必须有它：红冲已确认单据要求"往来账未核销"，
     * 没有反核销，用户就被卡在"请先反核销"这句提示上无路可走——提示指出了路，路却是断的。</p>
     *
     * <p>反核销不删除收付款单，而是置 REVERSED 并保留原金额：
     * 否则审计时无法解释"这笔 2850 的收款去哪了"。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void reverse(Long settlementId, String reason) {
        FinSettlement settlement = settlementMapper.selectById(settlementId);
        if (settlement == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "收付款单不存在");
        }
        if ("REVERSED".equals(settlement.getStatus())) {
            throw BizException.of(ErrorCode.FIN_SETTLEMENT_ALREADY_REVERSED, "该收付款单已反核销，不能重复操作");
        }
        if (!"CONFIRMED".equals(settlement.getStatus())) {
            throw BizException.of(ErrorCode.FIN_SETTLEMENT_NOT_REVERSIBLE,
                    "收付款单当前状态为 " + settlement.getStatus() + "，不允许反核销");
        }

        // CAS 抢占：并发双击时只有一个请求能把 CONFIRMED 改成 REVERSED，
        // 否则两个线程会各退一次余额，账上凭空多出钱。
        int cas = settlementMapper.update(null, new LambdaUpdateWrapper<FinSettlement>()
                .eq(FinSettlement::getId, settlementId)
                .eq(FinSettlement::getStatus, "CONFIRMED")
                .set(FinSettlement::getStatus, "REVERSED")
                .set(FinSettlement::getReversedAt, LocalDateTime.now())
                .set(FinSettlement::getReverseReason, reason));
        if (cas == 0) {
            throw BizException.of(ErrorCode.FIN_SETTLEMENT_ALREADY_REVERSED, "该收付款单已反核销，不能重复操作");
        }

        List<FinSettlementItem> items = itemsOf(settlementId);
        if (items.isEmpty()) {
            throw BizException.of(ErrorCode.SYSTEM_ERROR, "收付款单没有核销明细，无法反核销");
        }
        for (FinSettlementItem item : items) {
            FinArAp arAp = arApMapper.selectForUpdate(item.getArApId());
            if (arAp == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "被核销的往来账不存在：" + item.getArApId());
            }
            if ("REVERSED".equals(arAp.getStatus())) {
                throw BizException.of(ErrorCode.FIN_ACCOUNT_REVERSED_CANNOT_SETTLE,
                        "往来账 " + arAp.getDocNo() + " 已红冲，不能再反核销");
            }
            BigDecimal settled = arAp.getSettledAmount() == null ? BigDecimal.ZERO : arAp.getSettledAmount();
            BigDecimal after = settled.subtract(item.getAmount());
            if (after.signum() < 0) {
                throw BizException.of(ErrorCode.SYSTEM_ERROR,
                        "往来账 " + arAp.getDocNo() + " 的已核销金额不足以回退，数据异常");
            }
            BigDecimal balance = arAp.getAmount().subtract(after);
            arAp.setSettledAmount(after);
            arAp.setBalance(balance);
            arAp.setStatus(after.signum() == 0 ? "OPEN" : (balance.signum() == 0 ? "SETTLED" : "PARTIAL"));
            arApMapper.updateById(arAp);
        }
    }

    public PageResult<FinSettlement> page(PageQuery query) {
        QueryWrapper<FinSettlement> wrapper = new QueryWrapper<>();
        if (org.springframework.util.StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like("doc_no", kw).or().like("partner_name", kw));
        }
        wrapper.orderByDesc("settle_date").orderByDesc("created_at");
        return PageResult.of(settlementMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper));
    }

    public List<FinSettlementItem> itemsOf(Long settlementId) {
        return settlementItemMapper.selectList(new QueryWrapper<FinSettlementItem>()
                .eq("settlement_id", settlementId));
    }

    private String resolvePartnerName(String partnerType, Long partnerId) {
        if ("CUSTOMER".equals(partnerType)) {
            MdCustomer customer = customerMapper.selectById(partnerId);
            if (customer == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "客户不存在");
            }
            return customer.getName();
        }
        MdSupplier supplier = supplierMapper.selectById(partnerId);
        if (supplier == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "供应商不存在");
        }
        return supplier.getName();
    }
}