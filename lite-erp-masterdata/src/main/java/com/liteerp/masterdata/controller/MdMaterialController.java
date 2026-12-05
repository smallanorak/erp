package com.liteerp.masterdata.controller;

import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.service.MdMaterialService;
import com.liteerp.masterdata.support.AbstractMasterDataController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "11-物料")
@RestController
@RequestMapping("/api/md/materials")
public class MdMaterialController extends AbstractMasterDataController<MdMaterial, MdMaterialService> {

    private final MdMaterialService service;

    public MdMaterialController(MdMaterialService service) {
        this.service = service;
    }

    @Override
    protected MdMaterialService service() {
        return service;
    }

    @Override
    protected String moduleName() {
        return "物料";
    }
}