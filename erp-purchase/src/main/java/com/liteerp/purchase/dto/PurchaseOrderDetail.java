package com.liteerp.purchase.dto;

import com.liteerp.purchase.entity.PurOrder;
import com.liteerp.purchase.entity.PurOrderItem;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class PurchaseOrderDetail {

    private PurOrder order;
    private List<PurOrderItem> items;
}