package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.framework.excel.ExcelUtils;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.entity.MdUnit;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.mapper.MdUnitMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MdMaterialService extends AbstractMasterDataService<MdMaterialMapper, MdMaterial> {

    private final JdbcTemplate jdbcTemplate;
    private final MdUnitMapper unitMapper;

    public MdMaterialService(JdbcTemplate jdbcTemplate, MdUnitMapper unitMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.unitMapper = unitMapper;
    }

    @Override
    protected void keywordCondition(QueryWrapper<MdMaterial> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword)
                .or().like("name", keyword)
                .or().like("spec", keyword)
                .or().like("barcode", keyword));
    }

    @Override
    protected MdMaterial buildFromRow(ExcelUtils.ExcelRow row) {
        MdMaterial material = new MdMaterial();
        material.setCode(required(row, "物料编码"));
        material.setName(required(row, "物料名称"));
        material.setSpec(optional(row, "规格型号"));
        material.setCategory(optional(row, "分类"));
        material.setBarcode(optional(row, "条码"));
        material.setPurchasePrice(decimal(row, "参考采购价", false));
        material.setSalePrice(decimal(row, "参考销售价", false));
        material.setSafetyStock(decimal(row, "安全库存", false));
        material.setStatus(status(row));

        String unitName = optional(row, "计量单位");
        if (unitName != null) {
            MdUnit unit = unitMapper.selectOne(new QueryWrapper<MdUnit>().eq("name", unitName).last("limit 1"));
            if (unit == null) {
                throw BizException.of(ErrorCode.PARAM_ERROR,
                        "计量单位「" + unitName + "」不存在，请先在计量单位中维护");
            }
            material.setUnitId(unit.getId());
            material.setUnitName(unit.getName());
        }
        return material;
    }

    @Override
    public List<ExcelUtils.Column> templateColumns() {
        return List.of(
                new ExcelUtils.Column("物料编码", true, "唯一，重复会被拒绝", "M-2001"),
                new ExcelUtils.Column("物料名称", true, "中文名称", "六角螺栓 M8"),
                new ExcelUtils.Column("规格型号", false, "可留空", "M8×40"),
                new ExcelUtils.Column("分类", false, "可留空", "标准件"),
                new ExcelUtils.Column("计量单位", false, "需与系统内已有的单位名称一致", "个"),
                new ExcelUtils.Column("条码", false, "可留空", "6901234567890"),
                new ExcelUtils.Column("参考采购价", false, "数字，保留 2 位小数", "1.20"),
                new ExcelUtils.Column("参考销售价", false, "数字，保留 2 位小数", "1.80"),
                new ExcelUtils.Column("安全库存", false, "数字，低于该值触发预警", "500"),
                new ExcelUtils.Column("状态", false, "1 启用 / 0 停用，默认启用", "1"));
    }

    @Override
    protected void beforeDelete(Long id) {
        Long stock = jdbcTemplate.queryForObject(
                "select count(1) from inv_stock where material_id = ? and qty > 0 and deleted = 0",
                Long.class, id);
        if (stock != null && stock > 0) {
            throw BizException.of(ErrorCode.MASTER_DATA_IN_USE, "该物料仍有库存，不能删除");
        }
    }
}