package com.liteerp.masterdata.controller;

import com.liteerp.masterdata.entity.MdUnit;
import com.liteerp.masterdata.service.MdUnitService;
import com.liteerp.masterdata.support.AbstractMasterDataController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "15-计量单位")
@RestController
@RequestMapping("/api/md/units")
public class MdUnitController extends AbstractMasterDataController<MdUnit, MdUnitService> {

    private final MdUnitService service;

    public MdUnitController(MdUnitService service) {
        this.service = service;
    }

    @Override
    protected MdUnitService service() {
        return service;
    }

    @Override
    protected String moduleName() {
        return "计量单位";
    }
}