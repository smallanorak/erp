package com.liteerp.masterdata.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.masterdata.entity.MdCustomer;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MdCustomerMapper extends BaseMapper<MdCustomer> {
}