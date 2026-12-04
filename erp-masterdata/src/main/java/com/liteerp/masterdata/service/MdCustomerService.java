package com.liteerp.masterdata.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.mapper.MdCustomerMapper;
import com.liteerp.masterdata.support.AbstractMasterDataService;
import org.springframework.stereotype.Service;

@Service
public class MdCustomerService extends AbstractMasterDataService<MdCustomerMapper, MdCustomer> {

    @Override
    protected void keywordCondition(QueryWrapper<MdCustomer> wrapper, String keyword) {
        wrapper.and(w -> w.like("code", keyword)
                .or().like("name", keyword)
                .or().like("contact", keyword)
                .or().like("phone", keyword));
    }
}