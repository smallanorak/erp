package com.liteerp.masterdata.support;

/**
 * 具备编码 + 名称的主数据契约，供通用 CRUD 复用。
 */
public interface CodedEntity {

    Long getId();

    String getCode();

    String getName();

    /** 逻辑删除时要把编码让出来（见 AbstractMasterDataService#deleteData），故需要可写 */
    void setCode(String code);
}