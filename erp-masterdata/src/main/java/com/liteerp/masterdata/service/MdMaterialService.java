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

import java.math.BigDecimal;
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
    public Long saveData(MdMaterial entity) {
        checkAuxUnit(entity);
        return super.saveData(entity);
    }

    /**
     * 副单位校验：主数据是最便宜的纠错点，让它在这里就拦住。
     *
     * <p>不校验的后果很隐蔽——换算率配成 0，单据照常能保存，
     * 但库存会永远记成 0，等到对账才发现。</p>
     */
    private void checkAuxUnit(MdMaterial entity) {
        String auxName = entity.getAuxUnitName();
        if (auxName == null || auxName.isBlank()) {
            entity.setAuxUnitId(null);
            entity.setAuxUnitName(null);
            return;
        }
        if (auxName.equals(entity.getUnitName())) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "副单位不能与主单位相同");
        }
        if (entity.getAuxRate() == null || entity.getAuxRate().signum() <= 0) {
            throw BizException.of(ErrorCode.PARAM_ERROR, "配置副单位时必须填写大于 0 的换算率");
        }
        if (entity.getAuxUnitId() == null) {
            MdUnit unit = unitMapper.selectOne(
                    new QueryWrapper<MdUnit>().eq("name", auxName).last("limit 1"));
            if (unit != null) {
                entity.setAuxUnitId(unit.getId());
            }
        }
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

        // 副单位：与单元表、页面保存走同一套校验口径
        String auxUnitName = optional(row, "副单位");
        if (auxUnitName != null) {
            BigDecimal auxRate = decimal(row, "换算率", false);
            if (auxRate == null || auxRate.signum() <= 0) {
                throw BizException.of(ErrorCode.PARAM_ERROR,
                        "填了副单位「" + auxUnitName + "」就必须填大于 0 的换算率");
            }
            if (auxUnitName.equals(material.getUnitName())) {
                throw BizException.of(ErrorCode.PARAM_ERROR, "副单位不能与主单位相同");
            }
            material.setAuxUnitName(auxUnitName);
            material.setAuxRate(auxRate);
            MdUnit aux = unitMapper.selectOne(
                    new QueryWrapper<MdUnit>().eq("name", auxUnitName).last("limit 1"));
            if (aux != null) {
                material.setAuxUnitId(aux.getId());
            }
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
                new ExcelUtils.Column("副单位", false, "如吨、桶、箱；留空表示只按主单位录入", "吨"),
                new ExcelUtils.Column("换算率", false, "1 副单位 = 多少主单位；填副单位则必填", "1000"),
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