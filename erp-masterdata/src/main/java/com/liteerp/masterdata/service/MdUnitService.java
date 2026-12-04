package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.masterdata.entity.MdUnit;
import com.liteerp.masterdata.mapper.MdUnitMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

@Service
public class MdUnitService extends AbstractMasterDataService<MdUnitMapper, MdUnit> {

    @Override
    protected void keywordCondition(QueryWrapper<MdUnit> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword).or().like("name", keyword));
    }
}