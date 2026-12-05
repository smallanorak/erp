package com.liteerp.sales.dto;

import com.liteerp.sales.entity.SalOrder;
import com.liteerp.sales.entity.SalOrderItem;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class SalesOrderDetail {

    private SalOrder order;
    private List<SalOrderItem> items;
}