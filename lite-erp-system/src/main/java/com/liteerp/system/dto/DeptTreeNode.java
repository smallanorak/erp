package com.liteerp.system.dto;

import com.liteerp.system.entity.SysDept;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 部门树节点：组织架构页按层级展示，部门主管的"上级主管"也依赖这棵树的父级关系。
 */
@Data
public class DeptTreeNode {

    private Long id;
    private Long parentId;
    private String code;
    private String name;
    private Long leaderUserId;
    private String leaderName;
    private Integer status;
    private Integer sortNo;
    private List<DeptTreeNode> children = new ArrayList<>();

    public static DeptTreeNode of(SysDept dept) {
        DeptTreeNode node = new DeptTreeNode();
        node.setId(dept.getId());
        node.setParentId(dept.getParentId());
        node.setCode(dept.getCode());
        node.setName(dept.getName());
        node.setLeaderUserId(dept.getLeaderUserId());
        node.setLeaderName(dept.getLeaderName());
        node.setStatus(dept.getStatus());
        node.setSortNo(dept.getSortNo());
        return node;
    }
}