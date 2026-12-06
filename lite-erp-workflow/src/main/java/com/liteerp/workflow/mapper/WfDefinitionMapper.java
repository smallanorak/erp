package com.liteerp.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.liteerp.workflow.entity.WfDefinition;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WfDefinitionMapper extends BaseMapper<WfDefinition> {
}