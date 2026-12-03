package com.smartclinic.payments.web;

import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.payments.gateway.SandboxGateway;
import com.smartclinic.payments.service.PaymentService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The payer's own payments: receipts, status after returning from checkout, and the sandbox checkout. */
@RestController
@RequestMapping("/api/v1/me/payments")
public class PatientPaymentController {
    public record SandboxRequest(boolean success) {}

    private final PaymentService payments;
    private final ObjectProvider<SandboxGateway> sandbox;

    public PatientPaymentController(PaymentService payments, ObjectProvider<SandboxGateway> sandbox) {
        this.payments = payments;
        this.sandbox = sandbox;
    }

    @GetMapping
    public ApiResponse<List<PaymentTransaction>> list() {
        return ApiResponse.ok(payments.forPayer(CurrentUser.require().userId()));
    }

    @GetMapping("/{id}")
    public ApiResponse<PaymentTransaction> get(@PathVariable String id) {
        return ApiResponse.ok(payments.forPayer(CurrentUser.require().userId(), id));
    }

    /** Called by the return page: checks the real status with the provider; the redirect itself proves nothing. */
    @PostMapping("/{id}/reconcile")
    public ApiResponse<PaymentTransaction> reconcile(@PathVariable String id) {
        return ApiResponse.ok(payments.reconcileForPayer(CurrentUser.require().userId(), id));
    }

    @PostMapping("/{id}/sandbox-complete")
    public ApiResponse<PaymentTransaction> sandboxComplete(@PathVariable String id, @RequestBody SandboxRequest r) {
        SandboxGateway gw = sandbox.getIfAvailable();
        if (gw == null) throw new BusinessException(ErrorCode.NO_PAYMENT_PROVIDER, "The payment sandbox is disabled.");
        return ApiResponse.ok(payments.completeSandbox(CurrentUser.require().userId(), id, r.success(), gw));
    }
}
