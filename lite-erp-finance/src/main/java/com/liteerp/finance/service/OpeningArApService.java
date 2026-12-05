package com.liteerp.finance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.api.ImportResult;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.common.util.DocNoGenerator;
import com.liteerp.finance.entity.FinArAp;
import com.liteerp.finance.mapper.FinArApMapper;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.entity.MdSupplier;
import com.liteerp.masterdata.mapper.MdCustomerMapper;
import com.liteerp.masterdata.mapper.MdSupplierMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 期初往来账导入。
 *
 * <p>上线迁移的最后一块拼图：除了期初库存，老账套里往往还挂着一堆历史应收应付。
 * 之前没有入口，这些钱要么手工一条条录，要么干脆不录——系统上线第一天起账就对不平。</p>
 *
 * <p>与业务单据产生的往来账区别在于：期初挂账没有上游业务单据，来源类型记为
 * {@code OPENING_AR / OPENING_AP}，来源单号固定「期初挂账导入」。它同样进入台账、
 * 参与核销与汇总，只是在倒查链路里能一眼区分是历史遗留还是本期发生。</p>
 *
 * <p>校验口径与期初库存一致：全量校验、全成功才写库，任何一行错整批拒绝并报行号原因。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpeningArApService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final FinArApMapper arApMapper;
    private final MdCustomerMapper customerMapper;
    private final MdSupplierMapper supplierMapper;
    private final DocNoGenerator docNoGenerator;

    /**
     * 导期初往来账。
     *
     * @param type AR 应收（客户）/ AP 应付（供应商）
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importOpening(InputStream in, String type) {
        if (!"AR".equals(type) && !"AP".equals(type)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "往来类型只能是 AR（应收）或 AP（应付）");
        }
        List<ExcelUtils.ExcelRow> rows;
        try {
            rows = ExcelUtils.read(in);
        } catch (IllegalArgumentException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, e.getMessage());
        } catch (Exception e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "文件读取失败，请确认是 .xlsx 格式且未加密");
        }
        if (rows.isEmpty()) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "文件里没有可导入的数据（从第 2 行开始填写）");
        }

        Map<String, MdCustomer> customerByCode = new HashMap<>();
        Map<String, MdSupplier> supplierByCode = new HashMap<>();
        if ("AR".equals(type)) {
            for (MdCustomer c : customerMapper.selectList(null)) {
                customerByCode.putIfAbsent(c.getCode(), c);
            }
        } else {
            for (MdSupplier s : supplierMapper.selectList(null)) {
                supplierByCode.putIfAbsent(s.getCode(), s);
            }
        }

        List<OpeningLine> lines = new ArrayList<>();
        List<ImportResult.RowError> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (ExcelUtils.ExcelRow row : rows) {
            try {
                String code = cellRequired(row, "往来单位编码");
                BigDecimal amount = cellDecimal(row, "挂账金额", true);
                if (amount.signum() <= 0) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "挂账金额必须大于 0");
                }
                LocalDate bizDate = cellDate(row, "业务日期", false);
                LocalDate dueDate = cellDate(row, "到期日", false);
                String remark = cellOptional(row, "备注");

                String partnerName;
                Long partnerId;
                if ("AR".equals(type)) {
                    MdCustomer customer = customerByCode.get(code);
                    if (customer == null) {
                        throw BizException.of(ErrorCode.PARAM_ERROR, "客户编码 " + code + " 不存在");
                    }
                    partnerId = customer.getId();
                    partnerName = customer.getName();
                } else {
                    MdSupplier supplier = supplierByCode.get(code);
                    if (supplier == null) {
                        throw BizException.of(ErrorCode.PARAM_ERROR, "供应商编码 " + code + " 不存在");
                    }
                    partnerId = supplier.getId();
                    partnerName = supplier.getName();
                }
                if (!seen.add(type + "|" + code)) {
                    throw BizException.of(ErrorCode.PARAM_ERROR, "往来单位[" + code + "]在本文件中重复");
                }
                lines.add(new OpeningLine(partnerId, partnerName, amount, bizDate, dueDate, remark));
            } catch (BizException e) {
                errors.add(new ImportResult.RowError(row.getRowNo(), e.getMessage()));
            }
        }
        if (!errors.isEmpty()) {
            return ImportResult.rejected(rows.size(), errors);
        }

        String prefix = "AR".equals(type) ? "QY" : "QP";
        String sourceType = "AR".equals(type) ? "OPENING_AR" : "OPENING_AP";
        for (OpeningLine line : lines) {
            LocalDate bizDate = line.bizDate() == null ? LocalDate.now() : line.bizDate();
            LocalDate dueDate = line.dueDate() == null ? bizDate.plusDays(30) : line.dueDate();
            FinArAp arAp = new FinArAp();
            arAp.setDocNo(docNoGenerator.next(prefix));
            arAp.setType(type);
            arAp.setPartnerType("AR".equals(type) ? "CUSTOMER" : "SUPPLIER");
            arAp.setPartnerId(line.partnerId());
            arAp.setPartnerName(line.partnerName());
            arAp.setSourceType(sourceType);
            arAp.setSourceId(null);
            arAp.setSourceNo("期初挂账导入");
            arAp.setAmount(line.amount());
            arAp.setSettledAmount(BigDecimal.ZERO);
            arAp.setBalance(line.amount());
            arAp.setStatus("OPEN");
            arAp.setBizDate(bizDate);
            arAp.setDueDate(dueDate);
            arAp.setRemark(StringUtils.hasText(line.remark()) ? line.remark() : "期初挂账导入");
            arApMapper.insert(arAp);
        }
        log.info("期初往来账导入完成 type={} 行数={}", type, lines.size());
        return ImportResult.committed(rows.size(), lines.size());
    }

    /** 期初往来账导入模板列 */
    public List<ExcelUtils.Column> openingTemplateColumns(String type) {
        String partner = "AR".equals(type) ? "客户" : "供应商";
        return List.of(
                new ExcelUtils.Column("往来单位编码", true, "必须是系统内已有" + partner + "编码",
                        "AR".equals(type) ? "C-001" : "S-001"),
                new ExcelUtils.Column("挂账金额", true, "大于 0，单位元", "199.00"),
                new ExcelUtils.Column("业务日期", false, "格式 YYYY-MM-DD，留空取当天", "2026-01-01"),
                new ExcelUtils.Column("到期日", false, "格式 YYYY-MM-DD，留空按业务日期 +30 天", "2026-01-31"),
                new ExcelUtils.Column("备注", false, "可空", "上年结转"));
    }

    private String cellRequired(ExcelUtils.ExcelRow row, String header) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
        }
        return value.trim();
    }

    private String cellOptional(ExcelUtils.ExcelRow row, String header) {
        String value = row.get(header);
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private BigDecimal cellDecimal(ExcelUtils.ExcelRow row, String header, boolean required) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            if (required) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
            }
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不是有效数字：" + value);
        }
    }

    private LocalDate cellDate(ExcelUtils.ExcelRow row, String header, boolean required) {
        String value = row.get(header);
        if (!StringUtils.hasText(value)) {
            if (required) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」不能为空");
            }
            return null;
        }
        try {
            return LocalDate.parse(value.trim(), DAY);
        } catch (Exception e) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "「" + header + "」日期格式应为 YYYY-MM-DD：" + value);
        }
    }

    private record OpeningLine(Long partnerId, String partnerName, BigDecimal amount,
                               LocalDate bizDate, LocalDate dueDate, String remark) {
    }
}
