package com.smartclinic.patients.merge;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.domain.Demographics;
import com.smartclinic.patients.domain.Patient;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Joins two records of the same person in one clinic. Everything the clinic holds for the duplicate (visits,
 * appointments, prescriptions, documents, invoices, payments, chat, points…) moves to the record that is kept; each
 * moved item remembers where it came from (mergedFromPatientId). The duplicate's clinic record is closed (status
 * MERGED), never deleted, and the merge is audited with counts. Other clinics' data is not touched.
 */
@Service
public class PatientMergeService {
    /** Clinic-scoped collections holding a patientId. Add new ones here when the schema grows. */
    static final List<String> COLLECTIONS = List.of(
            "appointments", "medical_visits", "visit_amendments", "history_entries", "exam_orders", "prescriptions",
            "medical_documents", "document_extractions", "ai_suggestions", "ai_scribe_records", "followup_plans",
            "followup_escalations", "chat_sessions", "chat_blocks", "cash_entries", "payment_transactions",
            "loyalty_transactions", "insurance_coverages", "insurance_claims", "stock_movements", "patient_consents",
            "patient_invoices", "intake_requests", "guardian_links", "growth_measurements", "vaccinations",
            "dental_charts", "body_marks", "referrals", "staff_tasks", "survey_responses");

    public record Preview(String keepId, String mergeId, String keepName, String mergeName, Map<String, Long> counts, List<String> warnings) {}
    public record Result(String keptPatientId, Map<String, Long> moved) {}

    private final MongoTemplate mongo;
    private final PatientClinicLinkRepository links;
    private final PatientRepository patients;
    private final AuditService audit;

    public PatientMergeService(MongoTemplate mongo, PatientClinicLinkRepository links, PatientRepository patients, AuditService audit) {
        this.mongo = mongo;
        this.links = links;
        this.patients = patients;
        this.audit = audit;
    }

    public Preview preview(TenantContext ctx, String keepId, String mergeId) {
        var pair = pair(ctx, keepId, mergeId);
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String c : COLLECTIONS) {
            long n = mongo.count(scope(ctx, mergeId), c);
            if (n > 0) counts.put(c, n);
        }
        List<String> warnings = new ArrayList<>();
        Patient keep = patients.findById(keepId).orElseThrow();
        Patient merge = patients.findById(mergeId).orElseThrow();
        if (merge.getIdentity().getDateOfBirth() != null && keep.getIdentity().getDateOfBirth() != null
                && !merge.getIdentity().getDateOfBirth().equals(keep.getIdentity().getDateOfBirth())) {
            warnings.add("DIFFERENT_BIRTH_DATE");
        }
        String kp = pair.keep().getDemographics().getPhone(), mp = pair.merge().getDemographics().getPhone();
        if (kp != null && mp != null && !kp.equals(mp)) warnings.add("DIFFERENT_PHONE");
        return new Preview(keepId, mergeId, name(pair.keep()), name(pair.merge()), counts, warnings);
    }

    @Transactional
    public Result merge(TenantContext ctx, String keepId, String mergeId, String reason) {
        if (reason == null || reason.isBlank()) throw invalid("Give a reason for the merge.");
        var pair = pair(ctx, keepId, mergeId);
        Patient keep = patients.findById(keepId).orElseThrow();
        Patient merge = patients.findById(mergeId).orElseThrow();
        if (keep.getIdentity().getNationalIdSearchHash() != null && merge.getIdentity().getNationalIdSearchHash() != null
                && !keep.getIdentity().getNationalIdSearchHash().equals(merge.getIdentity().getNationalIdSearchHash())) {
            throw invalid("These records have different national IDs, so they are different people.");
        }
        if (merge.getPlatformUserId() != null && keep.getPlatformUserId() != null && !merge.getPlatformUserId().equals(keep.getPlatformUserId())) {
            throw invalid("Both records belong to different app accounts. They can't be merged.");
        }
        if (merge.getPlatformUserId() != null && keep.getPlatformUserId() == null) {
            throw invalid("Keep the record that is connected to the patient's app account (swap the two).");
        }
        Map<String, Long> moved = new LinkedHashMap<>();
        for (String c : COLLECTIONS) {
            long n = mongo.updateMulti(scope(ctx, mergeId),
                    new Update().set("patientId", keepId).set("mergedFromPatientId", mergeId), c).getModifiedCount();
            if (n > 0) moved.put(c, n);
        }
        // Fill gaps in the kept record from the duplicate; nothing already there is overwritten.
        Demographics k = pair.keep().getDemographics(), m = pair.merge().getDemographics();
        if (k.getPhone() == null) k.setPhone(m.getPhone());
        if (k.getEmail() == null) k.setEmail(m.getEmail());
        if (k.getCity() == null) k.setCity(m.getCity());
        if (k.getAddressDetails() == null) k.setAddressDetails(m.getAddressDetails());
        if (k.getEmergencyContactName() == null) { k.setEmergencyContactName(m.getEmergencyContactName()); k.setEmergencyContactPhone(m.getEmergencyContactPhone()); }
        var tags = new LinkedHashSet<>(pair.keep().getTags() == null ? List.<String>of() : pair.keep().getTags());
        if (pair.merge().getTags() != null) tags.addAll(pair.merge().getTags());
        pair.keep().setTags(new ArrayList<>(tags).subList(0, Math.min(10, tags.size())));
        if (pair.keep().getDateOfBirth() == null) pair.keep().setDateOfBirth(pair.merge().getDateOfBirth());
        links.save(pair.keep());
        pair.merge().setStatus("MERGED");
        pair.merge().setMergedIntoPatientId(keepId);
        links.save(pair.merge());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("mergedPatientId", mergeId);
        details.put("mergedMrn", pair.merge().getMedicalRecordNumber());
        details.put("moved", moved);
        details.put("at", Instant.now().toString());
        audit.record("PATIENT_MERGED", "Patient", keepId, AuditOutcome.SUCCESS, details);
        return new Result(keepId, moved);
    }

    private record Pair(PatientClinicLink keep, PatientClinicLink merge) {}

    private Pair pair(TenantContext ctx, String keepId, String mergeId) {
        if (keepId == null || keepId.equals(mergeId)) throw invalid("Choose two different patients.");
        var keep = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), keepId, "ACTIVE").orElseThrow(PatientMergeService::notFound);
        var merge = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), mergeId, "ACTIVE").orElseThrow(PatientMergeService::notFound);
        return new Pair(keep, merge);
    }

    private static Query scope(TenantContext ctx, String patientId) {
        return new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId));
    }

    private static String name(PatientClinicLink l) { return l.getDemographics() == null ? null : l.getDemographics().getFullName(); }
    private static BusinessException notFound() { return new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient record was not found."); }
    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
