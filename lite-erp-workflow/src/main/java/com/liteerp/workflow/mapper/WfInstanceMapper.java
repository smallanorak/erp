package com.liteerp.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.workflow.entity.WfInstance;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WfInstanceMapper extends BaseMapper<WfInstance> {
}