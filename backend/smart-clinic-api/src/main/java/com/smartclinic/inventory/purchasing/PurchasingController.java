package com.smartclinic.inventory.purchasing;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
public class PurchasingController {
    private final PurchasingService purchasing;

    public PurchasingController(PurchasingService purchasing) { this.purchasing = purchasing; }

    @GetMapping("/suppliers")
    @RequiresPermission(Permission.INVENTORY_VIEW)
    public ApiResponse<List<Supplier>> suppliers() { return ApiResponse.ok(purchasing.suppliers(TenantContexts.requireClinic())); }

    @PostMapping("/suppliers")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<Supplier> addSupplier(@RequestBody PurchasingService.SupplierInput in) {
        return ApiResponse.ok(purchasing.saveSupplier(TenantContexts.requireClinic(), null, in));
    }

    @PutMapping("/suppliers/{id}")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<Supplier> saveSupplier(@PathVariable String id, @RequestBody PurchasingService.SupplierInput in) {
        return ApiResponse.ok(purchasing.saveSupplier(TenantContexts.requireClinic(), id, in));
    }

    @DeleteMapping("/suppliers/{id}")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<Void> archiveSupplier(@PathVariable String id) {
        purchasing.archiveSupplier(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/purchase-orders")
    @RequiresPermission(Permission.INVENTORY_VIEW)
    public ApiResponse<List<PurchaseOrder>> orders(@RequestParam(defaultValue = "false") boolean open) {
        return ApiResponse.ok(purchasing.orders(TenantContexts.requireClinic(), open));
    }

    @GetMapping("/purchase-orders/suggestions")
    @RequiresPermission(Permission.INVENTORY_VIEW)
    public ApiResponse<List<PurchasingService.Suggestion>> suggestions() { return ApiResponse.ok(purchasing.suggestions(TenantContexts.requireClinic())); }

    @PostMapping("/purchase-orders")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<PurchaseOrder> create(@RequestBody PurchasingService.OrderInput in) {
        return ApiResponse.ok(purchasing.createOrder(TenantContexts.requireClinic(), in));
    }

    @PutMapping("/purchase-orders/{id}")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<PurchaseOrder> update(@PathVariable String id, @RequestBody PurchasingService.OrderInput in) {
        return ApiResponse.ok(purchasing.updateOrder(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/purchase-orders/{id}/place")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<PurchaseOrder> place(@PathVariable String id) { return ApiResponse.ok(purchasing.place(TenantContexts.requireClinic(), id)); }

    @PostMapping("/purchase-orders/{id}/receive")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<PurchaseOrder> receive(@PathVariable String id, @RequestBody List<PurchasingService.ReceiveLine> lines) {
        return ApiResponse.ok(purchasing.receive(TenantContexts.requireClinic(), id, lines));
    }

    @PostMapping("/purchase-orders/{id}/cancel")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<PurchaseOrder> cancel(@PathVariable String id) { return ApiResponse.ok(purchasing.cancelOrder(TenantContexts.requireClinic(), id)); }

    @GetMapping("/transfers")
    @RequiresPermission(Permission.INVENTORY_VIEW)
    public ApiResponse<List<StockTransfer>> transfers() { return ApiResponse.ok(purchasing.transfers(TenantContexts.requireClinic())); }

    @PostMapping("/transfers")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<StockTransfer> send(@RequestBody PurchasingService.TransferInput in) {
        return ApiResponse.ok(purchasing.send(TenantContexts.requireClinic(), in));
    }

    @PostMapping("/transfers/{id}/receive")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<StockTransfer> receiveTransfer(@PathVariable String id) {
        return ApiResponse.ok(purchasing.receiveTransfer(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/transfers/{id}/cancel")
    @RequiresPermission(Permission.INVENTORY_MANAGE)
    public ApiResponse<StockTransfer> cancelTransfer(@PathVariable String id) {
        return ApiResponse.ok(purchasing.cancelTransfer(TenantContexts.requireClinic(), id));
    }
}
