package com.smartclinic.clinical.summary;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/patients/{patientId}")
public class PatientSummaryController {
    private final PatientSummaryService summary;

    public PatientSummaryController(PatientSummaryService summary) { this.summary = summary; }

    @GetMapping("/summary-card")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<PatientSummaryService.Card> card(@PathVariable String patientId) {
        return ApiResponse.ok(summary.card(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/diagnosis-timeline")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<PatientSummaryService.Lane>> timeline(@PathVariable String patientId) {
        return ApiResponse.ok(summary.diagnosisTimeline(TenantContexts.requireClinic(), patientId));
    }
}
