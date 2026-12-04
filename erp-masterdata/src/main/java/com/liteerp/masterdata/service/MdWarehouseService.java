package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.mapper.MdWarehouseMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

@Service
public class MdWarehouseService extends AbstractMasterDataService<MdWarehouseMapper, MdWarehouse> {

    @Override
    protected void keywordCondition(QueryWrapper<MdWarehouse> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword).or().like("name", keyword));
    }
}