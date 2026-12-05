package com.liteerp.masterdata.controller;

import com.liteerp.masterdata.entity.MdCustomer;
import com.liteerp.masterdata.service.MdCustomerService;
import com.liteerp.masterdata.support.AbstractMasterDataController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "12-客户")
@RestController
@RequestMapping("/api/md/customers")
public class MdCustomerController extends AbstractMasterDataController<MdCustomer, MdCustomerService> {

    private final MdCustomerService service;

    public MdCustomerController(MdCustomerService service) {
        this.service = service;
    }

    @Override
    protected MdCustomerService service() {
        return service;
    }

    @Override
    protected String moduleName() {
        return "客户";
    }
}