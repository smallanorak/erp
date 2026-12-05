package com.liteerp.masterdata.controller;

import com.liteerp.masterdata.entity.MdSupplier;
import com.liteerp.masterdata.service.MdSupplierService;
import com.liteerp.masterdata.support.AbstractMasterDataController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "13-供应商")
@RestController
@RequestMapping("/api/md/suppliers")
public class MdSupplierController extends AbstractMasterDataController<MdSupplier, MdSupplierService> {

    private final MdSupplierService service;

    public MdSupplierController(MdSupplierService service) {
        this.service = service;
    }

    @Override
    protected MdSupplierService service() {
        return service;
    }

    @Override
    protected String moduleName() {
        return "供应商";
    }
}