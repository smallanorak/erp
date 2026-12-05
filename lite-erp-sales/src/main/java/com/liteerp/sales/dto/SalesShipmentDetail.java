package com.liteerp.sales.dto;

import com.liteerp.sales.entity.SalShipment;
import com.liteerp.sales.entity.SalShipmentItem;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class SalesShipmentDetail {

    private SalShipment shipment;
    private List<SalShipmentItem> items;
}