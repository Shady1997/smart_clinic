package com.smartclinic.clinical.labs;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class LabController {
    public record AckRequest(String action) {}

    private final LabTrendService trends;
    private final CriticalResultService critical;

    public LabController(LabTrendService trends, CriticalResultService critical) {
        this.trends = trends;
        this.critical = critical;
    }

    @GetMapping("/patients/{patientId}/lab-trends")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<LabTrendService.Series>> trends(@PathVariable String patientId) {
        return ApiResponse.ok(trends.trends(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/labs/critical")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<CriticalResultService.CriticalRow>> critical(@RequestParam(defaultValue = "false") boolean all) {
        return ApiResponse.ok(critical.open(TenantContexts.requireClinic(), all));
    }

    @PostMapping("/orders/{id}/acknowledge-critical")
    @RequiresPermission(Permission.VISIT_FINALIZE)
    public ApiResponse<ExamOrder> acknowledge(@PathVariable String id, @RequestBody AckRequest r) {
        return ApiResponse.ok(critical.acknowledge(TenantContexts.requireClinic(), id, r.action()));
    }

    @GetMapping("/labs/critical-limits")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<CriticalLimits> limits() { return ApiResponse.ok(critical.limits(TenantContexts.requireClinic())); }

    @PutMapping("/labs/critical-limits")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<CriticalLimits> saveLimits(@RequestBody CriticalResultService.LimitsInput in) {
        return ApiResponse.ok(critical.save(TenantContexts.requireClinic(), in));
    }
}
