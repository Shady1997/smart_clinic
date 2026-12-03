package com.smartclinic.clinical.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.domain.VisitAmendment;
import com.smartclinic.clinical.domain.VisitContent;
import com.smartclinic.clinical.domain.VisitType;
import com.smartclinic.clinical.service.TimelineService;
import com.smartclinic.clinical.service.VisitService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class VisitController {
    public record StartVisitRequest(@NotNull VisitType visitType, @Size(max = 500) String chiefComplaint, Instant visitDate,
                                    @Size(max = 40) String templateCode) {}
    public record TemplateRequest(@Size(max = 40) String templateCode, Long version) {}
    public record SaveDraftRequest(VisitType visitType, @NotNull @Valid VisitContent content, Long version) {}
    public record FinalizeRequest(Long version) {}
    public record AmendRequest(@NotBlank @Size(max = 500) String reason, @NotNull @Valid VisitContent content, Long version) {}

    private final VisitService visits;
    private final TimelineService timeline;

    public VisitController(VisitService visits, TimelineService timeline) {
        this.visits = visits;
        this.timeline = timeline;
    }

    @PostMapping("/patients/{patientId}/visits")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<MedicalVisit> start(@PathVariable String patientId, @Valid @RequestBody StartVisitRequest r) {
        return ApiResponse.ok(visits.start(TenantContexts.requireClinic(), patientId, r.visitType(), r.chiefComplaint(), r.visitDate(), r.templateCode()));
    }

    @PutMapping("/visits/{visitId}/template")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<MedicalVisit> changeTemplate(@PathVariable String visitId, @Valid @RequestBody TemplateRequest r) {
        return ApiResponse.ok(visits.changeTemplate(TenantContexts.requireClinic(), visitId, r.templateCode(), r.version()));
    }

    @GetMapping("/patients/{patientId}/visits")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<PageResult<VisitService.VisitSummary>> list(@PathVariable String patientId,
                                                                   @RequestParam(defaultValue = "0") int page,
                                                                   @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(visits.list(TenantContexts.requireClinic(), patientId, Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/patients/{patientId}/timeline")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<TimelineService.TimelineItem>> timeline(@PathVariable String patientId) {
        return ApiResponse.ok(timeline.timeline(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/visits/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<MedicalVisit> get(@PathVariable String id) {
        return ApiResponse.ok(visits.get(TenantContexts.requireClinic(), id));
    }

    @PutMapping("/visits/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<MedicalVisit> saveDraft(@PathVariable String id, @Valid @RequestBody SaveDraftRequest r) {
        return ApiResponse.ok(visits.updateDraft(TenantContexts.requireClinic(), id, r.visitType(), r.content(), r.version()));
    }

    @DeleteMapping("/visits/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<Void> discard(@PathVariable String id) {
        visits.discardDraft(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/visits/{id}/finalize")
    @RequiresPermission(Permission.VISIT_FINALIZE)
    public ApiResponse<MedicalVisit> finalizeVisit(@PathVariable String id, @RequestBody(required = false) FinalizeRequest r) {
        return ApiResponse.ok(visits.finalizeVisit(TenantContexts.requireClinic(), id, r == null ? null : r.version()));
    }

    @PostMapping("/visits/{id}/amendments")
    @RequiresPermission(Permission.VISIT_FINALIZE)
    public ApiResponse<MedicalVisit> amend(@PathVariable String id, @Valid @RequestBody AmendRequest r) {
        return ApiResponse.ok(visits.amend(TenantContexts.requireClinic(), id, r.reason(), r.content(), r.version()));
    }

    @GetMapping("/visits/{id}/amendments")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<VisitAmendment>> amendments(@PathVariable String id) {
        return ApiResponse.ok(visits.amendments(TenantContexts.requireClinic(), id));
    }
}
