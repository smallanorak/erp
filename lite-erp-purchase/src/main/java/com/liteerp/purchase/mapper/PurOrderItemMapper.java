package com.liteerp.purchase.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.purchase.entity.PurOrderItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

@Mapper
public interface PurOrderItemMapper extends BaseMapper<PurOrderItem> {

    @Select("select * from pur_order_item where id = #{id} and deleted = 0 for update")
    PurOrderItem selectForUpdate(@Param("id") Long id);

    @Select("select coalesce(sum(qty), 0) from pur_order_item where order_id = #{orderId} and deleted = 0")
    BigDecimal sumQty(@Param("orderId") Long orderId);

    @Select("select coalesce(sum(received_qty), 0) from pur_order_item where order_id = #{orderId} and deleted = 0")
    BigDecimal sumReceivedQty(@Param("orderId") Long orderId);
}