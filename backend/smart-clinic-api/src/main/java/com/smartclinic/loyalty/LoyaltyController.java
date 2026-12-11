package com.smartclinic.loyalty;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class LoyaltyController {
    public record AdjustRequest(int points, String note) {}

    private final LoyaltyService loyalty;
    private final PatientClinicLinkRepository links;

    public LoyaltyController(LoyaltyService loyalty, PatientClinicLinkRepository links) {
        this.loyalty = loyalty;
        this.links = links;
    }

    /** The current clinic's points program (any staff member may see it). */
    @GetMapping("/loyalty/program")
    @RequiresTenant(clinic = true)
    public ApiResponse<LoyaltyProgram> program() {
        return ApiResponse.ok(loyalty.program(TenantContexts.requireClinic().clinicId()));
    }

    @PutMapping("/loyalty/program")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<LoyaltyProgram> save(@RequestBody LoyaltyService.ProgramInput in) {
        return ApiResponse.ok(loyalty.saveProgram(TenantContexts.requireClinic(), in));
    }

    @GetMapping("/loyalty/patients/{patientId}")
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<LoyaltyService.Summary> patient(@PathVariable String patientId) {
        var ctx = TenantContexts.requireClinic();
        links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
        return ApiResponse.ok(loyalty.summary(ctx.clinicId(), patientId));
    }

    @PostMapping("/loyalty/patients/{patientId}/adjust")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<LoyaltyTransaction> adjust(@PathVariable String patientId, @RequestBody AdjustRequest r) {
        return ApiResponse.ok(loyalty.adjust(TenantContexts.requireClinic(), patientId, r.points(), r.note()));
    }

    /** Patient portal: my points at each clinic. */
    @GetMapping("/me/loyalty")
    public ApiResponse<List<LoyaltyService.Summary>> mine() {
        return ApiResponse.ok(loyalty.mine(CurrentUser.require().userId()));
    }
}
