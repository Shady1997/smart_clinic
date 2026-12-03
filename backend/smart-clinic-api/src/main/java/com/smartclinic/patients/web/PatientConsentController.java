package com.smartclinic.patients.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.consent.*;
import com.smartclinic.patients.service.PatientService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.EnumSet;
import java.util.List;

/** Staff-side consent records (SC-048), always through the active clinic's link to the patient. */
@RestController
@RequestMapping("/api/v1/patients")
public class PatientConsentController {
    public record RecordConsentRequest(@NotNull ConsentType type, @NotNull ConsentMethod method,
                                       @Size(max = 40) String policyVersion, @Pattern(regexp = "ar|en") String language) {}
    public record WithdrawRequest(@NotNull ConsentMethod method) {}
    public record ConnectRequest(@NotNull @Size(min = 8, max = 12) String code, boolean confirmNotDuplicate) {}

    private static final EnumSet<ConsentMethod> STAFF_METHODS =
            EnumSet.of(ConsentMethod.IN_CLINIC_WRITTEN, ConsentMethod.IN_CLINIC_VERBAL);

    private final PatientService patients;
    private final ConsentService consents;

    public PatientConsentController(PatientService patients, ConsentService consents) {
        this.patients = patients;
        this.consents = consents;
    }

    @GetMapping("/{id}/consents")
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<List<PatientConsent>> list(@PathVariable String id) {
        var ctx = TenantContexts.requireClinic();
        patients.assertLinked(ctx, id);
        return ApiResponse.ok(consents.history(id, ctx.clinicId()));
    }

    @PostMapping("/{id}/consents")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<PatientConsent> record(@PathVariable String id, @Valid @RequestBody RecordConsentRequest r) {
        var ctx = TenantContexts.requireClinic();
        patients.assertLinked(ctx, id);
        if (!STAFF_METHODS.contains(r.method())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Staff can record written or verbal consent only.");
        }
        if (r.type() == ConsentType.CLINIC_CONNECTION) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Clinic connection is created by the patient's share code.");
        }
        return ApiResponse.ok(consents.grant(ctx.userId(), id, ctx.organizationId(), ctx.clinicId(), r.type(),
                r.method(), r.policyVersion(), r.language()));
    }

    @PostMapping("/{id}/consents/{consentId}/withdraw")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<PatientConsent> withdraw(@PathVariable String id, @PathVariable String consentId,
                                                @Valid @RequestBody WithdrawRequest r) {
        var ctx = TenantContexts.requireClinic();
        patients.assertLinked(ctx, id);
        if (!STAFF_METHODS.contains(r.method())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Staff can record written or verbal withdrawal only.");
        }
        return ApiResponse.ok(consents.withdraw(ctx.userId(), id, ctx.clinicId(), consentId, r.method()));
    }

    @PostMapping("/connect")
    @RequiresPermission(Permission.PATIENT_CREATE)
    public ApiResponse<PatientService.PatientView> connect(@Valid @RequestBody ConnectRequest r) {
        return ApiResponse.ok(patients.connectByShareCode(TenantContexts.requireClinic(), r.code(), r.confirmNotDuplicate()));
    }
}
