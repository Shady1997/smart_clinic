package com.smartclinic.patients.merge;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/patients/{keepId}/merge")
public class PatientMergeController {
    public record MergeRequest(String mergePatientId, String reason) {}

    private final PatientMergeService merges;

    public PatientMergeController(PatientMergeService merges) { this.merges = merges; }

    @GetMapping("/preview")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<PatientMergeService.Preview> preview(@PathVariable String keepId, @RequestParam String mergePatientId) {
        return ApiResponse.ok(merges.preview(TenantContexts.requireClinic(), keepId, mergePatientId));
    }

    @PostMapping
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<PatientMergeService.Result> merge(@PathVariable String keepId, @RequestBody MergeRequest r) {
        return ApiResponse.ok(merges.merge(TenantContexts.requireClinic(), keepId, r.mergePatientId(), r.reason()));
    }
}
