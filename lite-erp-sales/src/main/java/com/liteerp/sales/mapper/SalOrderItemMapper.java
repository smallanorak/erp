package com.liteerp.sales.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.sales.entity.SalOrderItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

@Mapper
public interface SalOrderItemMapper extends BaseMapper<SalOrderItem> {

    @Select("select * from sal_order_item where id = #{id} and deleted = 0 for update")
    SalOrderItem selectForUpdate(@Param("id") Long id);

    @Select("select coalesce(sum(qty), 0) from sal_order_item where order_id = #{orderId} and deleted = 0")
    BigDecimal sumQty(@Param("orderId") Long orderId);

    @Select("select coalesce(sum(shipped_qty), 0) from sal_order_item where order_id = #{orderId} and deleted = 0")
    BigDecimal sumShippedQty(@Param("orderId") Long orderId);
}