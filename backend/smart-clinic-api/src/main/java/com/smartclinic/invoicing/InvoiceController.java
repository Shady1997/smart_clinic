package com.smartclinic.invoicing;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.patients.repo.PatientRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class InvoiceController {
    public record ReasonRequest(String reason) {}

    private final PatientInvoiceService invoices;
    private final PatientRepository patients;

    public InvoiceController(PatientInvoiceService invoices, PatientRepository patients) {
        this.invoices = invoices;
        this.patients = patients;
    }

    @GetMapping("/invoices")
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<PatientInvoiceService.ListView> list(@RequestParam(required = false) PatientInvoice.Status status,
                                                            @RequestParam(defaultValue = "false") boolean overdue,
                                                            @RequestParam(required = false) String patientId) {
        return ApiResponse.ok(invoices.list(TenantContexts.requireClinic(), status, overdue, patientId));
    }

    @GetMapping("/invoices/{id}")
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<PatientInvoice> get(@PathVariable String id) { return ApiResponse.ok(invoices.get(TenantContexts.requireClinic(), id)); }

    @PostMapping("/invoices")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> create(@RequestBody PatientInvoiceService.InvoiceInput in) {
        return ApiResponse.ok(invoices.create(TenantContexts.requireClinic(), in));
    }

    @PutMapping("/invoices/{id}")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> update(@PathVariable String id, @RequestBody PatientInvoiceService.InvoiceInput in) {
        return ApiResponse.ok(invoices.update(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/invoices/{id}/issue")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> issue(@PathVariable String id) { return ApiResponse.ok(invoices.issue(TenantContexts.requireClinic(), id)); }

    @PostMapping("/invoices/{id}/payments")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> pay(@PathVariable String id, @RequestBody PatientInvoiceService.PaymentInput in) {
        return ApiResponse.ok(invoices.pay(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/invoices/{id}/payments/{cashEntryId}/void")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> voidPayment(@PathVariable String id, @PathVariable String cashEntryId, @RequestBody ReasonRequest r) {
        return ApiResponse.ok(invoices.voidPayment(TenantContexts.requireClinic(), id, cashEntryId, r.reason()));
    }

    @PutMapping("/invoices/{id}/instalments")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> plan(@PathVariable String id, @RequestBody PatientInvoiceService.PlanInput in) {
        return ApiResponse.ok(invoices.plan(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/invoices/{id}/void")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<PatientInvoice> voidInvoice(@PathVariable String id, @RequestBody ReasonRequest r) {
        return ApiResponse.ok(invoices.voidInvoice(TenantContexts.requireClinic(), id, r.reason()));
    }

    @GetMapping("/patients/{patientId}/statement")
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<PatientInvoiceService.Statement> statement(@PathVariable String patientId) {
        return ApiResponse.ok(invoices.statement(TenantContexts.requireClinic(), patientId));
    }

    /** Patient portal: my invoices and balance. */
    @GetMapping("/me/invoices")
    public ApiResponse<PatientInvoiceService.Statement> mine() {
        var p = patients.findByPlatformUserId(CurrentUser.require().userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Complete your patient profile first."));
        return ApiResponse.ok(invoices.mine(p.getId()));
    }
}
