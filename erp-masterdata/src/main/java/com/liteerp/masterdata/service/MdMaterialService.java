package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.common.exception.BizException;
import com.liteerp.common.exception.ErrorCode;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class MdMaterialService extends AbstractMasterDataService<MdMaterialMapper, MdMaterial> {

    private final JdbcTemplate jdbcTemplate;

    public MdMaterialService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    protected void keywordCondition(QueryWrapper<MdMaterial> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword)
                .or().like("name", keyword)
                .or().like("spec", keyword)
                .or().like("barcode", keyword));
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