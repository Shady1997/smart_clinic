package com.smartclinic.clinical.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.service.HistoryService;
import com.smartclinic.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/patients/{patientId}/history")
public class HistoryController {
    public record EntryRequest(@NotNull HistoryCategory category, @NotBlank @Size(max = 200) String title,
                               @Size(max = 2000) String details, HistoryEntry.Severity severity,
                               @Size(max = 200) String reaction, @PastOrPresent LocalDate onsetDate,
                               HistoryEntry.Source source, String sourceVisitId, Long version) {
        HistoryService.EntryInput toInput() {
            return new HistoryService.EntryInput(category, title, details, severity, reaction, onsetDate, source, sourceVisitId);
        }
    }
    public record StatusRequest(@NotNull HistoryEntry.Status status) {}

    private final HistoryService history;

    public HistoryController(HistoryService history) { this.history = history; }

    @GetMapping
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<HistoryEntry>> list(@PathVariable String patientId) {
        return ApiResponse.ok(history.list(TenantContexts.requireClinic(), patientId));
    }

    @PostMapping
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<HistoryEntry> add(@PathVariable String patientId, @Valid @RequestBody EntryRequest r) {
        return ApiResponse.ok(history.add(TenantContexts.requireClinic(), patientId, r.toInput()));
    }

    @PutMapping("/{entryId}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<HistoryEntry> update(@PathVariable String patientId, @PathVariable String entryId,
                                            @Valid @RequestBody EntryRequest r) {
        return ApiResponse.ok(history.update(TenantContexts.requireClinic(), patientId, entryId, r.toInput(), r.version()));
    }

    @PutMapping("/{entryId}/status")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<HistoryEntry> status(@PathVariable String patientId, @PathVariable String entryId,
                                            @Valid @RequestBody StatusRequest r) {
        return ApiResponse.ok(history.setStatus(TenantContexts.requireClinic(), patientId, entryId, r.status()));
    }
}
