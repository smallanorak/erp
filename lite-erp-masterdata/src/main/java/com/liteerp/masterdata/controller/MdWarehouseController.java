package com.liteerp.masterdata.controller;

import com.liteerp.masterdata.entity.MdWarehouse;
import com.liteerp.masterdata.service.MdWarehouseService;
import com.liteerp.masterdata.support.AbstractMasterDataController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "14-仓库")
@RestController
@RequestMapping("/api/md/warehouses")
public class MdWarehouseController extends AbstractMasterDataController<MdWarehouse, MdWarehouseService> {

    private final MdWarehouseService service;

    public MdWarehouseController(MdWarehouseService service) {
        this.service = service;
    }

    @Override
    protected MdWarehouseService service() {
        return service;
    }

    @Override
    protected String moduleName() {
        return "仓库";
    }
}