package com.liteerp.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.finance.entity.FinArAp;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FinArApMapper extends BaseMapper<FinArAp> {

    @Select("select * from fin_ar_ap where id = #{id} and deleted = 0 for update")
    FinArAp selectForUpdate(@Param("id") Long id);
}