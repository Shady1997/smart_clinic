package com.smartclinic.catalog;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/catalog/services")
public class CatalogController {
    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) { this.catalog = catalog; }

    @GetMapping
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<List<ServiceItem>> list() { return ApiResponse.ok(catalog.list(TenantContexts.requireClinic())); }

    @PostMapping
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ServiceItem> create(@RequestBody CatalogService.ServiceInput in) {
        return ApiResponse.ok(catalog.create(TenantContexts.requireClinic(), in));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ServiceItem> update(@PathVariable String id, @RequestBody CatalogService.ServiceInput in) {
        return ApiResponse.ok(catalog.update(TenantContexts.requireClinic(), id, in));
    }
}
