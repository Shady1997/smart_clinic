package com.smartclinic.ai.web;

import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.service.AiService;
import com.smartclinic.ai.service.AiSuggestion;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class AiController {
    public record RequestBody_(String visitId, String language) {}
    public record AcceptRequest(String testName, String category, String priority, String medicationId) {}
    public record RejectRequest(@Size(max = 500) String reason) {}

    private final AiService ai;

    public AiController(AiService ai) { this.ai = ai; }

    @GetMapping("/patients/{patientId}/ai/status")
    @RequiresPermission(Permission.AI_ANALYSIS_VIEW)
    public ApiResponse<AiService.Status> status(@PathVariable String patientId) {
        return ApiResponse.ok(ai.status(TenantContexts.requireClinic(), patientId));
    }

    @PostMapping("/patients/{patientId}/ai/summary")
    @RequiresPermission(Permission.AI_ANALYSIS_REQUEST)
    public ApiResponse<AiSuggestion> summary(@PathVariable String patientId, @RequestBody(required = false) RequestBody_ r) {
        return ApiResponse.ok(ai.request(TenantContexts.requireClinic(), AiTask.HISTORY_SUMMARY, patientId,
                r == null ? null : r.visitId(), r == null ? null : r.language()));
    }

    @PostMapping("/patients/{patientId}/ai/exam-suggestions")
    @RequiresPermission(Permission.AI_ANALYSIS_REQUEST)
    public ApiResponse<AiSuggestion> exams(@PathVariable String patientId, @RequestBody RequestBody_ r) {
        return ApiResponse.ok(ai.request(TenantContexts.requireClinic(), AiTask.EXAM_SUGGESTIONS, patientId, r.visitId(), r.language()));
    }

    @PostMapping("/patients/{patientId}/ai/medication-suggestions")
    @RequiresPermission(Permission.AI_ANALYSIS_REQUEST)
    public ApiResponse<AiSuggestion> medications(@PathVariable String patientId, @RequestBody RequestBody_ r) {
        return ApiResponse.ok(ai.request(TenantContexts.requireClinic(), AiTask.MEDICATION_SUGGESTIONS, patientId, r.visitId(), r.language()));
    }

    @GetMapping("/patients/{patientId}/ai/suggestions")
    @RequiresPermission(Permission.AI_ANALYSIS_VIEW)
    public ApiResponse<List<AiSuggestion>> list(@PathVariable String patientId, @RequestParam(required = false) String visitId) {
        return ApiResponse.ok(ai.forPatient(TenantContexts.requireClinic(), patientId, visitId));
    }

    @GetMapping("/ai/suggestions/{id}")
    @RequiresPermission(Permission.AI_ANALYSIS_VIEW)
    public ApiResponse<AiSuggestion> get(@PathVariable String id) {
        return ApiResponse.ok(ai.get(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/ai/suggestions/{id}/items/{itemId}/accept")
    @RequiresPermission(Permission.AI_RECOMMENDATION_APPROVE)
    public ApiResponse<AiSuggestion> accept(@PathVariable String id, @PathVariable String itemId, @RequestBody(required = false) AcceptRequest r) {
        return ApiResponse.ok(ai.accept(TenantContexts.requireClinic(), id, itemId,
                r == null ? null : new AiService.AcceptInput(r.testName(), r.category(), r.priority(), r.medicationId())));
    }

    @PostMapping("/ai/suggestions/{id}/items/{itemId}/reject")
    @RequiresPermission(Permission.AI_RECOMMENDATION_APPROVE)
    public ApiResponse<AiSuggestion> reject(@PathVariable String id, @PathVariable String itemId, @RequestBody(required = false) RejectRequest r) {
        return ApiResponse.ok(ai.reject(TenantContexts.requireClinic(), id, itemId, r == null ? null : r.reason()));
    }
}
