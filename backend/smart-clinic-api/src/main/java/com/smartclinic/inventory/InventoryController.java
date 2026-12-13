package com.smartclinic.inventory;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {
    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) { this.inventory = inventory; }

    @GetMapping("/items")
    @RequiresPermission(Permission.INVENTORY_VIEW)
    public ApiResponse<InventoryService.Overview> list() {
        return ApiResponse.ok(inventory.overview(TenantContexts.requireClinic()));
    }

    @PostMapping("/items")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<InventoryService.ItemView> create(@RequestBody InventoryService.ItemInput in) {
        return ApiResponse.ok(inventory.create(TenantContexts.requireClinic(), in));
    }

    @PutMapping("/items/{id}")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<InventoryService.ItemView> update(@PathVariable String id, @RequestBody InventoryService.ItemInput in) {
        return ApiResponse.ok(inventory.update(TenantContexts.requireClinic(), id, in));
    }

    @DeleteMapping("/items/{id}")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<Void> archive(@PathVariable String id) {
        inventory.archive(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/items/{id}/receive")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<InventoryService.ItemView> receive(@PathVariable String id, @RequestBody InventoryService.ReceiveInput in) {
        return ApiResponse.ok(inventory.receive(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/items/{id}/dispense")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<InventoryService.ItemView> dispense(@PathVariable String id, @RequestBody InventoryService.ChangeInput in) {
        return ApiResponse.ok(inventory.dispense(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/items/{id}/adjust")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<InventoryService.ItemView> adjust(@PathVariable String id, @RequestBody InventoryService.ChangeInput in) {
        return ApiResponse.ok(inventory.adjust(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/items/{id}/remove-expired")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<InventoryService.ItemView> removeExpired(@PathVariable String id) {
        return ApiResponse.ok(inventory.removeExpired(TenantContexts.requireClinic(), id));
    }

    @GetMapping("/items/{id}/movements")
    @RequiresPermission(Permission.INVENTORY_VIEW)
    public ApiResponse<List<StockMovement>> movements(@PathVariable String id) {
        return ApiResponse.ok(inventory.movements(TenantContexts.requireClinic(), id));
    }
}
