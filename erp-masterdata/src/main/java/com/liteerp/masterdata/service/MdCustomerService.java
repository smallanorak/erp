package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.mapper.MdCustomerMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MdCustomerService extends AbstractMasterDataService<MdCustomerMapper, MdCustomer> {

    @Override
    protected void keywordCondition(QueryWrapper<MdCustomer> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword)
                .or().like("name", keyword)
                .or().like("contact", keyword)
                .or().like("phone", keyword));
    }

    @Override
    protected MdCustomer buildFromRow(ExcelUtils.ExcelRow row) {
        MdCustomer customer = new MdCustomer();
        customer.setCode(required(row, "客户编码"));
        customer.setName(required(row, "客户名称"));
        customer.setContact(optional(row, "联系人"));
        customer.setPhone(optional(row, "联系电话"));
        customer.setAddress(optional(row, "地址"));
        customer.setCreditLimit(decimal(row, "信用额度", false));
        customer.setStatus(status(row));
        return customer;
    }

    @Override
    public List<ExcelUtils.Column> templateColumns() {
        return List.of(
                new ExcelUtils.Column("客户编码", true, "唯一，重复会被拒绝", "C-1001"),
                new ExcelUtils.Column("客户名称", true, "中文全称", "青岛海联贸易有限公司"),
                new ExcelUtils.Column("联系人", false, "可留空", "张经理"),
                new ExcelUtils.Column("联系电话", false, "可留空", "13800000000"),
                new ExcelUtils.Column("地址", false, "可留空", "青岛市市南区香港中路 1 号"),
                new ExcelUtils.Column("信用额度", false, "数字，0 表示不限制", "50000"),
                new ExcelUtils.Column("状态", false, "1 启用 / 0 停用，默认启用", "1"));
    }
}