package com.smartclinic.referrals;

import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.repo.PatientRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class ReferralController {
    private final ReferralService referrals;
    private final PatientRepository patients;

    public ReferralController(ReferralService referrals, PatientRepository patients) {
        this.referrals = referrals;
        this.patients = patients;
    }

    @GetMapping("/patients/{patientId}/referrals")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<ReferralLetter>> list(@PathVariable String patientId) {
        return ApiResponse.ok(referrals.forPatient(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/patients/{patientId}/referrals/prefill")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<ReferralLetter> prefill(@PathVariable String patientId, @RequestParam(required = false) String visitId) {
        return ApiResponse.ok(referrals.prefill(TenantContexts.requireClinic(), patientId, visitId));
    }

    @PostMapping("/patients/{patientId}/referrals")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<ReferralLetter> create(@PathVariable String patientId, @RequestBody ReferralService.LetterInput in) {
        return ApiResponse.ok(referrals.create(TenantContexts.requireClinic(), patientId, in));
    }

    @GetMapping("/referrals/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<ReferralLetter> get(@PathVariable String id) { return ApiResponse.ok(referrals.get(TenantContexts.requireClinic(), id)); }

    @PutMapping("/referrals/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<ReferralLetter> update(@PathVariable String id, @RequestBody ReferralService.LetterInput in) {
        return ApiResponse.ok(referrals.update(TenantContexts.requireClinic(), id, in));
    }

    /** Only doctors sign referral letters. */
    @PostMapping("/referrals/{id}/issue")
    @RequiresPermission(Permission.VISIT_FINALIZE)
    public ApiResponse<ReferralLetter> issue(@PathVariable String id) { return ApiResponse.ok(referrals.issue(TenantContexts.requireClinic(), id)); }

    @PostMapping("/referrals/{id}/cancel")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<ReferralLetter> cancel(@PathVariable String id) { return ApiResponse.ok(referrals.cancel(TenantContexts.requireClinic(), id)); }

    @GetMapping("/me/referrals")
    public ApiResponse<List<ReferralLetter>> mine() {
        var p = patients.findByPlatformUserId(CurrentUser.require().userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Complete your patient profile first."));
        return ApiResponse.ok(referrals.issuedFor(p.getId()));
    }
}
