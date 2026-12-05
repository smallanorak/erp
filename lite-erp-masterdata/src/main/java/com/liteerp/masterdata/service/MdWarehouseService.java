package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MdWarehouseService extends AbstractMasterDataService<MdWarehouseMapper, MdWarehouse> {

    @Override
    protected void keywordCondition(QueryWrapper<MdWarehouse> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword).or().like("name", keyword));
    }

    @Override
    protected MdWarehouse buildFromRow(ExcelUtils.ExcelRow row) {
        MdWarehouse warehouse = new MdWarehouse();
        warehouse.setCode(required(row, "仓库编码"));
        warehouse.setName(required(row, "仓库名称"));
        warehouse.setAddress(optional(row, "地址"));
        warehouse.setManager(optional(row, "负责人"));
        warehouse.setPhone(optional(row, "联系电话"));
        warehouse.setStatus(status(row));
        return warehouse;
    }

    @Override
    public List<ExcelUtils.Column> templateColumns() {
        return List.of(
                new ExcelUtils.Column("仓库编码", true, "唯一，重复会被拒绝", "W-1001"),
                new ExcelUtils.Column("仓库名称", true, "中文名称", "二号成品仓"),
                new ExcelUtils.Column("地址", false, "可留空", "青岛市黄岛区仓储路 8 号"),
                new ExcelUtils.Column("负责人", false, "可留空", "王主管"),
                new ExcelUtils.Column("联系电话", false, "可留空", "13700000000"),
                new ExcelUtils.Column("状态", false, "1 启用 / 0 停用，默认启用", "1"));
    }
}