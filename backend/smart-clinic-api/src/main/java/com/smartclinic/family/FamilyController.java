package com.smartclinic.family;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class FamilyController {
    private final FamilyService family;

    public FamilyController(FamilyService family) { this.family = family; }

    @GetMapping("/api/v1/patients/{patientId}/guardians")
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<List<GuardianLink>> guardians(@PathVariable String patientId) {
        return ApiResponse.ok(family.guardiansOf(TenantContexts.requireClinic(), patientId));
    }

    @PostMapping("/api/v1/patients/{patientId}/guardians")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<GuardianLink> add(@PathVariable String patientId, @RequestBody FamilyService.LinkInput in) {
        return ApiResponse.ok(family.add(TenantContexts.requireClinic(), patientId, in));
    }

    @DeleteMapping("/api/v1/patients/{patientId}/guardians/{linkId}")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<Void> remove(@PathVariable String patientId, @PathVariable String linkId) {
        family.remove(TenantContexts.requireClinic(), patientId, linkId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/api/v1/me/family")
    public ApiResponse<List<FamilyService.Dependent>> mine() {
        return ApiResponse.ok(family.myFamily(CurrentUser.require().userId()));
    }
}
