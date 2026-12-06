package com.liteerp.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.liteerp.common.model.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 部门。flat 结构（parent_id 保留但当前只有一层）：
 * 中小企业组织不超过两级，做树形拖拽的时间不如留给审批链。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dept")
@Schema(description = "部门")
public class SysDept extends BaseEntity {

    private Long parentId;
    private String code;
    private String name;

    @Schema(description = "部门负责人（审批链 DEPT_MANAGER 节点解析到这里）")
    private Long leaderUserId;
    private String leaderName;

    private Integer sortNo;
    private Integer status;
    private String remark;
}