package com.smartclinic.invoicing;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.invoicing.eta.EtaProperties;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Invoice and tax settings of the current clinic. The ETA client secret is write-only. */
@RestController
@RequestMapping("/api/v1/billing-settings")
public class BillingSettingsController {
    public record View(String legalName, String taxRegistrationNumber, String branchCode, String activityCode, int paymentTermsDays,
                       String invoiceFooter, boolean etaEnabled, String etaClientId, boolean etaSecretSet, String etaPosSerial,
                       String etaPosOsVersion, boolean etaAvailable, String etaEnvironment) {}
    public record Input(String legalName, String taxRegistrationNumber, String branchCode, String activityCode, Integer paymentTermsDays,
                        String invoiceFooter, Boolean etaEnabled, String etaClientId, String etaClientSecret, String etaPosSerial, String etaPosOsVersion) {}

    private final BillingSettingsRepository repo;
    private final FieldEncryptor crypto;
    private final EtaProperties eta;
    private final AuditService audit;

    public BillingSettingsController(BillingSettingsRepository repo, FieldEncryptor crypto, EtaProperties eta, AuditService audit) {
        this.repo = repo;
        this.crypto = crypto;
        this.eta = eta;
        this.audit = audit;
    }

    @GetMapping
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<View> get() {
        var ctx = TenantContexts.requireClinic();
        return ApiResponse.ok(view(repo.findByClinicId(ctx.clinicId()).orElseGet(BillingSettings::new)));
    }

    @PutMapping
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<View> save(@RequestBody Input in) {
        var ctx = TenantContexts.requireClinic();
        var s = repo.findByClinicId(ctx.clinicId()).orElseGet(() -> {
            var n = new BillingSettings();
            n.setClinicId(ctx.clinicId());
            n.setOrganizationId(ctx.organizationId());
            return n;
        });
        s.setLegalName(trim(in.legalName(), 200));
        String rin = in.taxRegistrationNumber() == null ? null : in.taxRegistrationNumber().replaceAll("\\s", "");
        if (rin != null && !rin.isEmpty() && !rin.matches("\\d{9}")) throw invalid("The tax registration number has 9 digits.");
        s.setTaxRegistrationNumber(rin == null || rin.isEmpty() ? null : rin);
        if (in.branchCode() != null) s.setBranchCode(trim(in.branchCode(), 10));
        if (in.activityCode() != null) s.setActivityCode(trim(in.activityCode(), 10));
        int terms = in.paymentTermsDays() == null ? 0 : in.paymentTermsDays();
        if (terms < 0 || terms > 365) throw invalid("Payment terms must be between 0 and 365 days.");
        s.setPaymentTermsDays(terms);
        s.setInvoiceFooter(trim(in.invoiceFooter(), 500));
        s.setEtaClientId(trim(in.etaClientId(), 100));
        if (in.etaClientSecret() != null && !in.etaClientSecret().isBlank()) s.setEtaClientSecretEncrypted(crypto.encrypt(in.etaClientSecret().trim()));
        s.setEtaPosSerial(trim(in.etaPosSerial(), 100));
        if (in.etaPosOsVersion() != null) s.setEtaPosOsVersion(trim(in.etaPosOsVersion(), 50));
        boolean wantEta = Boolean.TRUE.equals(in.etaEnabled());
        if (wantEta && (s.getTaxRegistrationNumber() == null || s.getLegalName() == null || s.getEtaClientId() == null
                || s.getEtaClientSecretEncrypted() == null || s.getEtaPosSerial() == null)) {
            throw invalid("To send e-receipts, fill in the legal name, tax registration number, ETA client ID and secret, and POS serial.");
        }
        s.setEtaEnabled(wantEta);
        s = repo.save(s);
        audit.record("BILLING_SETTINGS_UPDATED", "BillingSettings", s.getId(), AuditOutcome.SUCCESS, Map.of("etaEnabled", wantEta));
        return ApiResponse.ok(view(s));
    }

    private View view(BillingSettings s) {
        return new View(s.getLegalName(), s.getTaxRegistrationNumber(), s.getBranchCode(), s.getActivityCode(), s.getPaymentTermsDays(),
                s.getInvoiceFooter(), s.isEtaEnabled(), s.getEtaClientId(), s.getEtaClientSecretEncrypted() != null, s.getEtaPosSerial(),
                s.getEtaPosOsVersion(), eta != null && eta.on(), eta == null ? null : eta.environment());
    }

    private static String trim(String v, int max) {
        if (v == null || v.isBlank()) return null;
        String t = v.strip();
        if (t.length() > max) throw invalid("Some text is too long. Shorten it and try again.");
        return t;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
