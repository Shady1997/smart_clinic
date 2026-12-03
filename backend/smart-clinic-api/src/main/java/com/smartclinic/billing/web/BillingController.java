package com.smartclinic.billing.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.billing.Invoice;
import com.smartclinic.billing.PlanCatalog;
import com.smartclinic.billing.Subscription;
import com.smartclinic.billing.SubscriptionService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class BillingController {
    public record CheckoutRequest(@NotNull String planCode, @NotNull PlanCatalog.Cycle cycle) {}

    private final SubscriptionService subscriptions;

    public BillingController(SubscriptionService subscriptions) { this.subscriptions = subscriptions; }

    @GetMapping("/plans")
    public ApiResponse<List<PlanCatalog.Plan>> plans() {
        return ApiResponse.ok(subscriptions.plans());
    }

    /** Status for every member (drives the app banner). */
    @GetMapping("/organizations/{id}/subscription/status")
    @RequiresTenant
    public ApiResponse<SubscriptionService.StatusView> status(@PathVariable String id) {
        same(id);
        return ApiResponse.ok(subscriptions.status(id));
    }

    @GetMapping("/organizations/{id}/subscription")
    @RequiresPermission(Permission.SUBSCRIPTION_MANAGE)
    public ApiResponse<SubscriptionService.Overview> overview(@PathVariable String id) {
        same(id);
        return ApiResponse.ok(subscriptions.overview(TenantContexts.require()));
    }

    @PostMapping("/organizations/{id}/subscription/quote")
    @RequiresPermission(Permission.SUBSCRIPTION_MANAGE)
    public ApiResponse<SubscriptionService.Quote> quote(@PathVariable String id, @RequestBody CheckoutRequest r) {
        same(id);
        return ApiResponse.ok(subscriptions.quote(TenantContexts.require(), r.planCode(), r.cycle()));
    }

    @PostMapping("/organizations/{id}/subscription/checkout")
    @RequiresPermission(Permission.SUBSCRIPTION_MANAGE)
    public ApiResponse<SubscriptionService.CheckoutResult> checkout(@PathVariable String id, @RequestBody CheckoutRequest r,
                                                                    @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        same(id);
        return ApiResponse.ok(subscriptions.checkout(TenantContexts.require(), r.planCode(), r.cycle(), key));
    }

    @PostMapping("/organizations/{id}/subscription/cancel")
    @RequiresPermission(Permission.SUBSCRIPTION_MANAGE)
    public ApiResponse<Subscription> cancel(@PathVariable String id) {
        same(id);
        return ApiResponse.ok(subscriptions.setCancelAtPeriodEnd(TenantContexts.require(), true));
    }

    @PostMapping("/organizations/{id}/subscription/resume")
    @RequiresPermission(Permission.SUBSCRIPTION_MANAGE)
    public ApiResponse<Subscription> resume(@PathVariable String id) {
        same(id);
        return ApiResponse.ok(subscriptions.setCancelAtPeriodEnd(TenantContexts.require(), false));
    }

    @GetMapping("/organizations/{id}/subscription/invoices/{invoiceId}")
    @RequiresPermission(Permission.SUBSCRIPTION_MANAGE)
    public ApiResponse<Invoice> invoice(@PathVariable String id, @PathVariable String invoiceId) {
        same(id);
        return ApiResponse.ok(subscriptions.invoice(TenantContexts.require(), invoiceId));
    }

    private static void same(String id) {
        if (!id.equals(TenantContexts.require().organizationId())) {
            throw new BusinessException(ErrorCode.TENANT_ACCESS_DENIED, "You don't have access to this organization.");
        }
    }
}
