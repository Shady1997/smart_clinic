package com.smartclinic.referrals;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.Diagnosis;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.repo.HistoryEntryRepository;
import com.smartclinic.clinical.repo.MedicalVisitRepository;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.service.ClinicSequenceService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class ReferralService {
    public record LetterInput(String visitId, ReferralLetter.Urgency urgency, String toSpecialty, String toName, String toFacility, String toContact,
                              String reason, String question, String history, String findings, String diagnoses, String medications,
                              String allergies, String investigations) {}

    private final MongoTemplate mongo;
    private final ClinicalAccess access;
    private final HistoryEntryRepository history;
    private final MedicalVisitRepository visits;
    private final PatientClinicLinkRepository links;
    private final ClinicSequenceService sequences;
    private final AuditService audit;

    public ReferralService(MongoTemplate mongo, ClinicalAccess access, HistoryEntryRepository history, MedicalVisitRepository visits,
                           PatientClinicLinkRepository links, ClinicSequenceService sequences, AuditService audit) {
        this.mongo = mongo;
        this.access = access;
        this.history = history;
        this.visits = visits;
        this.links = links;
        this.sequences = sequences;
        this.audit = audit;
    }

    public List<ReferralLetter> forPatient(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200), ReferralLetter.class);
    }

    public ReferralLetter get(TenantContext ctx, String id) {
        var l = require(ctx, id);
        audit.record("REFERRAL_VIEWED", "ReferralLetter", id, AuditOutcome.SUCCESS, Map.of());
        return l;
    }

    /** A new letter filled from the record; nothing is saved until the doctor saves it. */
    public ReferralLetter prefill(TenantContext ctx, String patientId, String visitId) {
        access.requirePatient(ctx, patientId);
        var l = new ReferralLetter();
        l.setPatientId(patientId);
        l.setPatientName(patientName(ctx, patientId));
        l.setVisitId(visitId);
        List<HistoryEntry> active = history.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId).stream()
                .filter(h -> h.getStatus() == HistoryEntry.Status.ACTIVE).toList();
        l.setAllergies(join(active, HistoryCategory.ALLERGY, true));
        l.setMedications(join(active, HistoryCategory.CURRENT_MEDICATION, false));
        String conditions = join(active, HistoryCategory.CHRONIC_CONDITION, false);
        String surgeries = join(active, HistoryCategory.PAST_SURGERY, false);
        l.setHistory(List.of(conditions == null ? "" : conditions, surgeries == null ? "" : "Past surgery: " + surgeries).stream()
                .filter(s -> !s.isBlank()).collect(Collectors.joining("\n")));

        MedicalVisit v = visitId != null && !visitId.isBlank()
                ? visits.findByIdAndClinicId(visitId, ctx.clinicId()).filter(x -> patientId.equals(x.getPatientId())).orElse(null)
                : visits.findByClinicIdAndPatientIdOrderByVisitDateDesc(ctx.clinicId(), patientId, PageRequest.of(0, 1)).stream().findFirst().orElse(null);
        if (v != null && v.getContent() != null) {
            l.setVisitId(v.getId());
            var c = v.getContent();
            l.setReason(c.getChiefComplaint());
            l.setFindings(c.getExaminationFindings());
            l.setDiagnoses(c.getDiagnoses().stream().map(ReferralService::diagnosis).collect(Collectors.joining("\n")));
        }
        List<ExamOrder> results = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("status").is(ExamOrder.Status.RESULTED)).with(Sort.by(Sort.Direction.DESC, "resultedAt")).limit(5), ExamOrder.class);
        l.setInvestigations(results.stream().map(o -> o.getTestName() + ": " + Objects.toString(o.getResultSummary(), "")
                + (Boolean.TRUE.equals(o.getResultAbnormal()) ? " (abnormal)" : "")).collect(Collectors.joining("\n")));
        return l;
    }

    public ReferralLetter create(TenantContext ctx, String patientId, LetterInput in) {
        access.requirePatient(ctx, patientId);
        var l = new ReferralLetter();
        l.setOrganizationId(ctx.organizationId());
        l.setClinicId(ctx.clinicId());
        l.setPatientId(patientId);
        l.setPatientName(patientName(ctx, patientId));
        l.setDoctorId(ctx.userId());
        l.setDoctorName(access.displayName(ctx.userId()));
        apply(l, in);
        l = mongo.save(l);
        audit.record("REFERRAL_DRAFTED", "ReferralLetter", l.getId(), AuditOutcome.SUCCESS, Map.of());
        return l;
    }

    public ReferralLetter update(TenantContext ctx, String id, LetterInput in) {
        var l = require(ctx, id);
        if (l.getStatus() != ReferralLetter.Status.DRAFT) throw invalid("An issued letter can't be changed. Write a new one.");
        apply(l, in);
        return mongo.save(l);
    }

    public ReferralLetter issue(TenantContext ctx, String id) {
        var l = require(ctx, id);
        if (l.getStatus() != ReferralLetter.Status.DRAFT) throw invalid("An issued letter can't be changed. Write a new one.");
        if (blank(l.getReason())) throw invalid("Write the reason for the referral.");
        l.setStatus(ReferralLetter.Status.ISSUED);
        l.setIssuedAt(Instant.now());
        l.setDoctorId(ctx.userId());
        l.setDoctorName(access.displayName(ctx.userId()));
        l.setNumber("REF-" + Year.now().getValue() + "-" + String.format("%05d", sequences.next(ctx.clinicId(), "referral")));
        l = mongo.save(l);
        audit.record("REFERRAL_ISSUED", "ReferralLetter", id, AuditOutcome.SUCCESS, Map.of("number", l.getNumber()));
        return l;
    }

    public ReferralLetter cancel(TenantContext ctx, String id) {
        var l = require(ctx, id);
        l.setStatus(ReferralLetter.Status.CANCELLED);
        l = mongo.save(l);
        audit.record("REFERRAL_CANCELLED", "ReferralLetter", id, AuditOutcome.SUCCESS, Map.of());
        return l;
    }

    /** Issued letters for the patient portal. */
    public List<ReferralLetter> issuedFor(String patientId) {
        return mongo.find(new Query(Criteria.where("patientId").is(patientId).and("status").is(ReferralLetter.Status.ISSUED))
                .with(Sort.by(Sort.Direction.DESC, "issuedAt")).limit(100), ReferralLetter.class);
    }

    private void apply(ReferralLetter l, LetterInput in) {
        if (in == null) throw invalid("Write the reason for the referral.");
        if (blank(in.toSpecialty()) && blank(in.toName()) && blank(in.toFacility())) throw invalid("Say who the patient is referred to: a specialty, doctor or hospital.");
        l.setVisitId(blank(in.visitId()) ? l.getVisitId() : in.visitId());
        l.setUrgency(in.urgency() == null ? ReferralLetter.Urgency.ROUTINE : in.urgency());
        l.setToSpecialty(clip(in.toSpecialty(), 120));
        l.setToName(clip(in.toName(), 120));
        l.setToFacility(clip(in.toFacility(), 160));
        l.setToContact(clip(in.toContact(), 160));
        l.setReason(clip(in.reason(), 2000));
        l.setQuestion(clip(in.question(), 1000));
        l.setHistory(clip(in.history(), 4000));
        l.setFindings(clip(in.findings(), 4000));
        l.setDiagnoses(clip(in.diagnoses(), 2000));
        l.setMedications(clip(in.medications(), 2000));
        l.setAllergies(clip(in.allergies(), 1000));
        l.setInvestigations(clip(in.investigations(), 4000));
    }

    private ReferralLetter require(TenantContext ctx, String id) {
        var l = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), ReferralLetter.class);
        if (l == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This referral letter was not found.");
        access.requirePatient(ctx, l.getPatientId());
        return l;
    }

    private String patientName(TenantContext ctx, String patientId) {
        return links.findByClinicIdAndPatientId(ctx.clinicId(), patientId).map(x -> x.getDemographics().getFullName()).orElse(null);
    }

    private static String join(List<HistoryEntry> entries, HistoryCategory cat, boolean withReaction) {
        String s = entries.stream().filter(h -> h.getCategory() == cat)
                .map(h -> h.getTitle() + (withReaction && !blank(h.getReaction()) ? " (" + h.getReaction() + ")" : "")
                        + (!withReaction && !blank(h.getDetails()) ? " — " + h.getDetails() : ""))
                .collect(Collectors.joining("\n"));
        return s.isBlank() ? null : s;
    }

    private static String diagnosis(Diagnosis d) {
        return (blank(d.getCode()) ? "" : d.getCode() + " ") + d.getDescription()
                + (d.getCertainty() == Diagnosis.Certainty.CONFIRMED ? "" : " (" + d.getCertainty().name().toLowerCase() + ")");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String clip(String s, int max) {
        if (blank(s)) return null;
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
