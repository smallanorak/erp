package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.masterdata.entity.MdSupplier;
import com.liteerp.masterdata.mapper.MdSupplierMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MdSupplierService extends AbstractMasterDataService<MdSupplierMapper, MdSupplier> {

    @Override
    protected void keywordCondition(QueryWrapper<MdSupplier> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword)
                .or().like("name", keyword)
                .or().like("contact", keyword)
                .or().like("phone", keyword));
    }

    @Override
    protected MdSupplier buildFromRow(ExcelUtils.ExcelRow row) {
        MdSupplier supplier = new MdSupplier();
        supplier.setCode(required(row, "供应商编码"));
        supplier.setName(required(row, "供应商名称"));
        supplier.setContact(optional(row, "联系人"));
        supplier.setPhone(optional(row, "联系电话"));
        supplier.setAddress(optional(row, "地址"));
        supplier.setBankName(optional(row, "开户行"));
        supplier.setBankAccount(optional(row, "银行账号"));
        supplier.setStatus(status(row));
        return supplier;
    }

    @Override
    public List<ExcelUtils.Column> templateColumns() {
        return List.of(
                new ExcelUtils.Column("供应商编码", true, "唯一，重复会被拒绝", "S-1001"),
                new ExcelUtils.Column("供应商名称", true, "中文全称", "青岛金属材料有限公司"),
                new ExcelUtils.Column("联系人", false, "可留空", "李经理"),
                new ExcelUtils.Column("联系电话", false, "可留空", "13900000000"),
                new ExcelUtils.Column("地址", false, "可留空", "青岛市城阳区工业园"),
                new ExcelUtils.Column("开户行", false, "可留空", "中国银行青岛分行"),
                new ExcelUtils.Column("银行账号", false, "可留空，用于付款", "6217000000000000000"),
                new ExcelUtils.Column("状态", false, "1 启用 / 0 停用，默认启用", "1"));
    }
}