package com.liteerp.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.inventory.entity.InvStock;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface InvStockMapper extends BaseMapper<InvStock> {

    /**
     * 加行锁读取库存。所有库存变动必须先拿到这一行，才能保证并发下不超卖。
     */
    @Select("""
            select * from inv_stock
            where warehouse_id = #{warehouseId} and material_id = #{materialId} and deleted = 0
            for update
            """)
    InvStock selectForUpdate(@Param("warehouseId") Long warehouseId, @Param("materialId") Long materialId);
}