package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.masterdata.entity.MdSupplier;
import com.liteerp.masterdata.mapper.MdSupplierMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

@Service
public class MdSupplierService extends AbstractMasterDataService<MdSupplierMapper, MdSupplier> {

    @Override
    protected void keywordCondition(QueryWrapper<MdSupplier> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword)
                .or().like("name", keyword)
                .or().like("contact", keyword)
                .or().like("phone", keyword));
    }
}