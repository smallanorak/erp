package com.liteerp.purchase.dto;

import com.liteerp.purchase.entity.PurReceipt;
import com.liteerp.purchase.entity.PurReceiptItem;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class PurchaseReceiptDetail {

    private PurReceipt receipt;
    private List<PurReceiptItem> items;
}