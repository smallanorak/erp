package com.liteerp.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.workflow.entity.WfTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface WfTaskMapper extends BaseMapper<WfTask> {

    /**
     * 处理待办时用状态做条件更新（CAS）：两个人同时点"通过"，
     * 只有一个能把 PENDING 改成 APPROVED，另一个影响行数为 0 直接判为已处理。
     * 没有这一步，会签/并签场景会重复生成下一节点待办、重复过账。
     */
    @Update("""
            update wf_task
               set status = #{status},
                   comment = #{comment},
                   handled_at = #{handledAt},
                   handled_by = #{handledBy},
                   handled_by_name = #{handledByName},
                   reject_mode = #{rejectMode},
                   updated_at = CURRENT_TIMESTAMP
             where id = #{id} and status = 'PENDING'
            """)
    int handlePending(@Param("id") Long id,
                      @Param("status") String status,
                      @Param("comment") String comment,
                      @Param("handledAt") LocalDateTime handledAt,
                      @Param("handledBy") Long handledBy,
                      @Param("handledByName") String handledByName,
                      @Param("rejectMode") String rejectMode);
}