package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.masterdata.entity.MdUnit;
import com.liteerp.masterdata.mapper.MdUnitMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MdUnitService extends AbstractMasterDataService<MdUnitMapper, MdUnit> {

    @Override
    protected void keywordCondition(QueryWrapper<MdUnit> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword).or().like("name", keyword));
    }

    @Override
    protected MdUnit buildFromRow(ExcelUtils.ExcelRow row) {
        MdUnit unit = new MdUnit();
        unit.setCode(required(row, "单位编码"));
        unit.setName(required(row, "单位名称"));
        unit.setStatus(status(row));
        return unit;
    }

    @Override
    public List<ExcelUtils.Column> templateColumns() {
        return List.of(
                new ExcelUtils.Column("单位编码", true, "唯一，重复会被拒绝", "U-1010"),
                new ExcelUtils.Column("单位名称", true, "中文名称，物料导入时按此匹配", "箱"),
                new ExcelUtils.Column("状态", false, "1 启用 / 0 停用，默认启用", "1"));
    }
}