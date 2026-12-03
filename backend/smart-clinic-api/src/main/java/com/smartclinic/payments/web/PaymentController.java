package com.smartclinic.payments.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.payments.service.PaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

/** Clinic-side payments (SC-151, SC-154). */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
    public record RefundRequest(@Positive Long amountMinor, @Size(max = 300) String reason) {}

    private final PaymentService payments;

    public PaymentController(PaymentService payments) { this.payments = payments; }

    @GetMapping
    @RequiresPermission(Permission.PAYMENT_VIEW)
    public ApiResponse<PageResult<PaymentTransaction>> list(@RequestParam(defaultValue = "0") int page,
                                                            @RequestParam(defaultValue = "30") int size) {
        return ApiResponse.ok(payments.forClinic(TenantContexts.requireClinic(), Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.PAYMENT_VIEW)
    public ApiResponse<PaymentTransaction> get(@PathVariable String id) {
        return ApiResponse.ok(payments.forClinic(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/{id}/refund")
    @RequiresPermission(Permission.PAYMENT_REFUND)
    public ApiResponse<PaymentTransaction> refund(@PathVariable String id, @Valid @RequestBody RefundRequest r) {
        return ApiResponse.ok(payments.refundByStaff(TenantContexts.requireClinic(), id, r.amountMinor(), r.reason()));
    }
}
