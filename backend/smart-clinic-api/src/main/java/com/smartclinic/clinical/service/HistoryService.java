package com.smartclinic.clinical.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.repo.HistoryEntryRepository;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Service
public class HistoryService {
    public record EntryInput(HistoryCategory category, String title, String details, HistoryEntry.Severity severity,
                             String reaction, LocalDate onsetDate, HistoryEntry.Source source, String sourceVisitId) {}

    private final HistoryEntryRepository entries;
    private final ClinicalAccess access;
    private final AuditService audit;

    public HistoryService(HistoryEntryRepository entries, ClinicalAccess access, AuditService audit) {
        this.entries = entries;
        this.access = access;
        this.audit = audit;
    }

    public List<HistoryEntry> list(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        return entries.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId);
    }

    public HistoryEntry add(TenantContext ctx, String patientId, EntryInput in) {
        access.requirePatient(ctx, patientId);
        var e = new HistoryEntry();
        e.setOrganizationId(ctx.organizationId());
        e.setClinicId(ctx.clinicId());
        e.setPatientId(patientId);
        e.setCategory(in.category());
        apply(e, in);
        e.setSource(in.source() == null ? HistoryEntry.Source.CLINICIAN_RECORDED : in.source());
        e.setSourceVisitId(in.sourceVisitId());
        e.setRecordedByName(access.displayName(ctx.userId()));
        e = entries.save(e);
        audit.record("HISTORY_ENTRY_ADDED", "HistoryEntry", e.getId(), AuditOutcome.SUCCESS,
                Map.of("patientId", patientId, "category", in.category().name()));
        return e;
    }

    public HistoryEntry update(TenantContext ctx, String patientId, String entryId, EntryInput in, Long expectedVersion) {
        var e = require(ctx, patientId, entryId);
        if (e.getStatus() == HistoryEntry.Status.ENTERED_IN_ERROR) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Entries marked as errors cannot be edited. Add a new entry instead.");
        }
        if (expectedVersion != null && !expectedVersion.equals(e.getVersion())) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT, "This entry was changed elsewhere. Reload and try again.");
        }
        apply(e, in);
        e = entries.save(e);
        audit.record("HISTORY_ENTRY_UPDATED", "HistoryEntry", e.getId(), AuditOutcome.SUCCESS, Map.of("patientId", patientId));
        return e;
    }

    public HistoryEntry setStatus(TenantContext ctx, String patientId, String entryId, HistoryEntry.Status status) {
        var e = require(ctx, patientId, entryId);
        if (e.getStatus() == HistoryEntry.Status.ENTERED_IN_ERROR) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This entry is already marked as an error.");
        }
        e.setStatus(status);
        e.setStatusChangedAt(Instant.now());
        e.setStatusChangedBy(ctx.userId());
        e = entries.save(e);
        audit.record("HISTORY_ENTRY_STATUS", "HistoryEntry", e.getId(), AuditOutcome.SUCCESS,
                Map.of("patientId", patientId, "status", status.name()));
        return e;
    }

    private HistoryEntry require(TenantContext ctx, String patientId, String entryId) {
        access.requirePatient(ctx, patientId);
        return entries.findByIdAndClinicIdAndPatientId(entryId, ctx.clinicId(), patientId)
                .orElseThrow(() -> new BusinessException(ErrorCode.HISTORY_ENTRY_NOT_FOUND, "History entry not found."));
    }

    private static void apply(HistoryEntry e, EntryInput in) {
        e.setTitle(in.title().trim());
        e.setDetails(in.details() == null || in.details().isBlank() ? null : in.details().trim());
        e.setOnsetDate(in.onsetDate());
        boolean allergy = e.getCategory() == HistoryCategory.ALLERGY;
        e.setSeverity(allergy ? in.severity() : null);
        e.setReaction(allergy && in.reaction() != null && !in.reaction().isBlank() ? in.reaction().trim() : null);
    }
}
