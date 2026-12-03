package com.smartclinic.clinical.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.*;
import com.smartclinic.clinical.repo.MedicalVisitRepository;
import com.smartclinic.clinical.repo.VisitAmendmentRepository;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Visit lifecycle (Epic 06): a DRAFT belongs to its doctor and can be edited freely; once
 * FINALIZED it is locked and every change becomes an immutable VisitAmendment.
 */
@Service
public class VisitService {
    public record VisitSummary(String id, Instant visitDate, VisitType visitType, VisitStatus status,
                               String chiefComplaint, String primaryDiagnosis, String doctorName,
                               int amendmentCount) {}

    private static final List<String> CONTENT_FIELDS = List.of(
            "chiefComplaint", "symptoms", "vitals", "examinationFindings", "assessment", "diagnoses", "plan", "followUpDate", "specialtyValues");

    private final MedicalVisitRepository visits;
    private final VisitAmendmentRepository amendments;
    private final ClinicRepository clinics;
    private final ClinicalAccess access;
    private final AuditService audit;
    private final ObjectMapper mapper;

    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.specialty.SpecialtyTemplateService> templatesProvider;

    @org.springframework.beans.factory.annotation.Autowired
    void setTemplates(org.springframework.beans.factory.ObjectProvider<com.smartclinic.specialty.SpecialtyTemplateService> p) {
        this.templatesProvider = p;
    }

    public VisitService(MedicalVisitRepository visits, VisitAmendmentRepository amendments, ClinicRepository clinics,
                        ClinicalAccess access, AuditService audit, ObjectMapper mapper) {
        this.visits = visits;
        this.amendments = amendments;
        this.clinics = clinics;
        this.access = access;
        this.audit = audit;
        this.mapper = mapper;
    }

    public MedicalVisit start(TenantContext ctx, String patientId, VisitType type, String chiefComplaint, Instant visitDate) {
        return start(ctx, patientId, type, chiefComplaint, visitDate, null);
    }

    /** templateCode null → the clinic's main specialty template, if one exists. */
    public MedicalVisit start(TenantContext ctx, String patientId, VisitType type, String chiefComplaint, Instant visitDate, String templateCode) {
        access.requirePatient(ctx, patientId);
        var v = new MedicalVisit();
        v.setOrganizationId(ctx.organizationId());
        v.setClinicId(ctx.clinicId());
        v.setPatientId(patientId);
        v.setDoctorId(ctx.userId());
        v.setDoctorName(access.displayName(ctx.userId()));
        v.setSpecialtyCode(clinics.findByIdAndOrganizationId(ctx.clinicId(), ctx.organizationId())
                .map(c -> c.getSpecialtyCode()).orElse(null));
        v.setVisitType(type);
        v.setVisitDate(visitDate == null ? Instant.now() : visitDate);
        v.getContent().setChiefComplaint(chiefComplaint == null ? null : chiefComplaint.trim());
        String code = templateCode != null && !templateCode.isBlank() ? templateCode
                : v.getSpecialtyCode() != null ? v.getSpecialtyCode() : "GENERAL_PRACTICE";   // clinics without a specialty use general practice
        var template = templatesProvider.getObject().resolveLatest(ctx.organizationId(), code);
        if (template.isPresent()) applyTemplate(v, template.get());
        if (templateCode != null && !templateCode.isBlank() && v.getTemplateCode() == null) {
            throw new BusinessException(ErrorCode.TEMPLATE_NOT_FOUND, "That specialty template isn't available.");
        }
        v = visits.save(v);
        audit.record("VISIT_CREATED", "MedicalVisit", v.getId(), AuditOutcome.SUCCESS, Map.of("patientId", patientId));
        return v;
    }

    public PageResult<VisitSummary> list(TenantContext ctx, String patientId, int page, int size) {
        access.requirePatient(ctx, patientId);
        var p = visits.findByClinicIdAndPatientIdOrderByVisitDateDesc(ctx.clinicId(), patientId, PageRequest.of(page, size));
        return new PageResult<>(p.getContent().stream().map(VisitService::summary).toList(), page, size, p.getTotalElements());
    }

    public MedicalVisit get(TenantContext ctx, String visitId) {
        var v = require(ctx, visitId);
        audit.record("VISIT_VIEWED", "MedicalVisit", visitId, AuditOutcome.SUCCESS, Map.of());
        return v;
    }

    public MedicalVisit updateDraft(TenantContext ctx, String visitId, VisitType type, VisitContent content, Long expectedVersion) {
        var v = require(ctx, visitId);
        if (v.getStatus() != VisitStatus.DRAFT) {
            throw new BusinessException(ErrorCode.VISIT_NOT_EDITABLE, "This visit is finalized. Use an amendment to correct it.");
        }
        requireAuthor(ctx, v);
        checkVersion(v.getVersion(), expectedVersion);
        if (type != null) v.setVisitType(type);
        v.setContent(withCleanSpecialty(ctx, v, normalize(content), false));
        v = visits.save(v);
        audit.record("VISIT_DRAFT_SAVED", "MedicalVisit", visitId, AuditOutcome.SUCCESS, Map.of());
        return v;
    }

    public MedicalVisit finalizeVisit(TenantContext ctx, String visitId, Long expectedVersion) {
        var v = require(ctx, visitId);
        if (v.getStatus() != VisitStatus.DRAFT) {
            throw new BusinessException(ErrorCode.VISIT_NOT_EDITABLE, "This visit is already finalized.");
        }
        requireAuthor(ctx, v);
        checkVersion(v.getVersion(), expectedVersion);
        var c = v.getContent();
        if (isBlank(c.getChiefComplaint())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Add the chief complaint before finalizing.");
        }
        if (isBlank(c.getAssessment()) && (c.getDiagnoses() == null || c.getDiagnoses().isEmpty())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Add an assessment or at least one diagnosis before finalizing.");
        }
        withCleanSpecialty(ctx, v, c, true); // required specialty fields
        v.setStatus(VisitStatus.FINALIZED);
        v.setFinalizedAt(Instant.now());
        v.setFinalizedBy(ctx.userId());
        v = visits.save(v);
        audit.record("VISIT_FINALIZED", "MedicalVisit", visitId, AuditOutcome.SUCCESS, Map.of());
        return v;
    }

    /** Discarding is allowed only for the author's own unsigned draft. */
    public void discardDraft(TenantContext ctx, String visitId) {
        var v = require(ctx, visitId);
        if (v.getStatus() != VisitStatus.DRAFT) {
            throw new BusinessException(ErrorCode.VISIT_NOT_EDITABLE, "Finalized visits cannot be deleted.");
        }
        requireAuthor(ctx, v);
        visits.delete(v);
        audit.record("VISIT_DRAFT_DISCARDED", "MedicalVisit", visitId, AuditOutcome.SUCCESS, Map.of());
    }

    @Transactional
    public MedicalVisit amend(TenantContext ctx, String visitId, String reason, VisitContent content, Long expectedVersion) {
        var v = require(ctx, visitId);
        if (v.getStatus() != VisitStatus.FINALIZED) {
            throw new BusinessException(ErrorCode.VISIT_NOT_FINALIZED, "Drafts are edited directly, not amended.");
        }
        checkVersion(v.getVersion(), expectedVersion);
        if (isBlank(reason)) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Give a reason for the amendment.");

        VisitContent before = copy(v.getContent());
        VisitContent after = withCleanSpecialty(ctx, v, normalize(content), true);
        List<String> changed = changedFields(before, after);
        if (changed.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Nothing was changed.");

        var a = new VisitAmendment();
        a.setOrganizationId(v.getOrganizationId());
        a.setClinicId(v.getClinicId());
        a.setPatientId(v.getPatientId());
        a.setVisitId(v.getId());
        a.setSequence(v.getAmendmentCount() + 1);
        a.setReason(reason.trim());
        a.setChangedFields(changed);
        a.setBefore(before);
        a.setAfter(copy(after));
        a.setAmendedBy(ctx.userId());
        a.setAmendedByName(access.displayName(ctx.userId()));
        a.setAmendedAt(Instant.now());
        amendments.insert(a);

        v.setContent(after);
        v.setAmendmentCount(a.getSequence());
        v.setLastAmendedAt(a.getAmendedAt());
        v = visits.save(v);
        audit.record("VISIT_AMENDED", "MedicalVisit", visitId, AuditOutcome.SUCCESS,
                Map.of("sequence", a.getSequence(), "fields", changed));
        return v;
    }

    /** Switch a draft to another template. Allowed only while no specialty values have been entered. */
    public MedicalVisit changeTemplate(TenantContext ctx, String visitId, String templateCode, Long expectedVersion) {
        var v = require(ctx, visitId);
        if (v.getStatus() != VisitStatus.DRAFT) throw new BusinessException(ErrorCode.VISIT_NOT_EDITABLE, "Finalized visits keep their template.");
        requireAuthor(ctx, v);
        checkVersion(v.getVersion(), expectedVersion);
        if (v.getContent().getSpecialtyValues() != null && !v.getContent().getSpecialtyValues().isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Clear the specialty fields before switching templates.");
        }
        if (templateCode == null || templateCode.isBlank()) {
            v.setTemplateOwner(null);
            v.setTemplateCode(null);
            v.setTemplateVersion(null);
        } else {
            var t = templatesProvider.getObject().resolveLatest(ctx.organizationId(), templateCode)
                    .orElseThrow(() -> new BusinessException(ErrorCode.TEMPLATE_NOT_FOUND, "That specialty template isn't available."));
            applyTemplate(v, t);
        }
        v = visits.save(v);
        audit.record("VISIT_TEMPLATE_CHANGED", "MedicalVisit", visitId, AuditOutcome.SUCCESS, Map.of("template", Objects.toString(templateCode, "")));
        return v;
    }

    private static void applyTemplate(MedicalVisit v, com.smartclinic.specialty.SpecialtyTemplate t) {
        v.setTemplateOwner(t.getOwnerKey());
        v.setTemplateCode(t.getCode());
        v.setTemplateVersion(t.getVersion());
    }

    /** Validates specialty values against the visit's own template version (never the latest one). */
    private VisitContent withCleanSpecialty(TenantContext ctx, MedicalVisit v, VisitContent c, boolean finalizing) {
        if (v.getTemplateCode() == null) {
            if (c.getSpecialtyValues() != null && !c.getSpecialtyValues().isEmpty()) {
                throw new BusinessException(ErrorCode.SPECIALTY_VALUES_INVALID, "This visit has no specialty template.");
            }
            c.setSpecialtyValues(new java.util.LinkedHashMap<>());
            return c;
        }
        var t = templatesProvider.getObject().version(ctx.organizationId(), v.getTemplateOwner(), v.getTemplateCode(), v.getTemplateVersion());
        List<String> errors = new ArrayList<>();
        var cleaned = com.smartclinic.specialty.TemplateValidator.clean(t, c.getSpecialtyValues(), finalizing, errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.SPECIALTY_VALUES_INVALID,
                    finalizing && errors.stream().allMatch(e -> e.endsWith(": required"))
                            ? "Complete the required specialty fields before finalizing." : "Some specialty fields are not valid.",
                    Map.of("fields", errors));
        }
        c.setSpecialtyValues(cleaned);
        return c;
    }

    public List<VisitAmendment> amendments(TenantContext ctx, String visitId) {
        require(ctx, visitId);
        return amendments.findByClinicIdAndVisitIdOrderBySequenceAsc(ctx.clinicId(), visitId);
    }

    /** Clinic-scoped lookup plus an active patient link; anything else looks like "not found". */
    MedicalVisit require(TenantContext ctx, String visitId) {
        var v = visits.findByIdAndClinicId(visitId, ctx.clinicId()).orElseThrow(() -> {
            audit.record("VISIT_ACCESS", "MedicalVisit", visitId, AuditOutcome.DENIED, Map.of("reason", "NOT_IN_CLINIC"));
            return new BusinessException(ErrorCode.VISIT_NOT_FOUND, "Visit not found.");
        });
        access.requirePatient(ctx, v.getPatientId());
        return v;
    }

    private static void requireAuthor(TenantContext ctx, MedicalVisit v) {
        if (!v.getDoctorId().equals(ctx.userId())) {
            throw new BusinessException(ErrorCode.NOT_VISIT_AUTHOR, "Only the doctor who started this visit can edit or finalize it.");
        }
    }

    private static void checkVersion(Long current, Long expected) {
        if (expected != null && !expected.equals(current)) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT, "This visit was changed elsewhere. Reload to see the latest version.");
        }
    }

    private List<String> changedFields(VisitContent a, VisitContent b) {
        JsonNode x = mapper.valueToTree(a), y = mapper.valueToTree(b);
        List<String> out = new ArrayList<>();
        for (String f : CONTENT_FIELDS) {
            if (!Objects.equals(x.get(f), y.get(f))) out.add(f);
        }
        return out;
    }

    private VisitContent copy(VisitContent c) {
        return mapper.convertValue(c, VisitContent.class);
    }

    private VisitContent normalize(VisitContent c) {
        VisitContent n = c == null ? new VisitContent() : copy(c);
        if (n.getSymptoms() == null) n.setSymptoms(new ArrayList<>());
        if (n.getDiagnoses() == null) n.setDiagnoses(new ArrayList<>());
        if (n.getVitals() == null) n.setVitals(new VitalSigns());
        if (n.getSpecialtyValues() == null) n.setSpecialtyValues(new java.util.LinkedHashMap<>());
        n.setChiefComplaint(trimToNull(n.getChiefComplaint()));
        n.setExaminationFindings(trimToNull(n.getExaminationFindings()));
        n.setAssessment(trimToNull(n.getAssessment()));
        n.setPlan(trimToNull(n.getPlan()));
        n.getDiagnoses().forEach(d -> {
            if (d.getCode() != null && d.getCode().isBlank()) d.setCode(null);
        });
        return n;
    }

    static VisitSummary summary(MedicalVisit v) {
        var c = v.getContent();
        String primary = c.getDiagnoses() == null ? null : c.getDiagnoses().stream()
                .filter(d -> d.getKind() == Diagnosis.Kind.PRIMARY).map(Diagnosis::getDescription).findFirst()
                .orElse(c.getDiagnoses().isEmpty() ? null : c.getDiagnoses().get(0).getDescription());
        return new VisitSummary(v.getId(), v.getVisitDate(), v.getVisitType(), v.getStatus(), c.getChiefComplaint(),
                primary, v.getDoctorName(), v.getAmendmentCount());
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
    private static String trimToNull(String s) { return isBlank(s) ? null : s.trim(); }
}
