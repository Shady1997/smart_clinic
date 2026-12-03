package com.smartclinic.patients.consent;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Records and answers consent questions. Callers are responsible for having verified that
 * the actor may act for (patientId, clinicId) — staff via the clinic link, patients via ownership.
 */
@Service
public class ConsentService {
    /** Placeholder until each country profile ships reviewed consent wording (blueprint 15.1). */
    public static final String DEFAULT_POLICY_VERSION = "draft-2026-11";

    private final PatientConsentRepository consents;
    private final AuditService audit;

    public ConsentService(PatientConsentRepository consents, AuditService audit) {
        this.consents = consents;
        this.audit = audit;
    }

    /** Idempotent: an already-active consent of the same type is returned unchanged. */
    public PatientConsent grant(String actorId, String patientId, String organizationId, String clinicId,
                                ConsentType type, ConsentMethod method, String policyVersion, String language) {
        var existing = consents.findFirstByPatientIdAndClinicIdAndTypeAndStatus(
                patientId, clinicId, type, PatientConsent.Status.GRANTED);
        if (existing.isPresent()) return existing.get();
        var c = new PatientConsent();
        c.setPatientId(patientId);
        c.setOrganizationId(organizationId);
        c.setClinicId(clinicId);
        c.setType(type);
        c.setMethod(method);
        c.setPolicyVersion(policyVersion == null ? DEFAULT_POLICY_VERSION : policyVersion);
        c.setLanguage(language);
        c.setGrantedAt(Instant.now());
        c.setRecordedBy(actorId);
        c = consents.save(c);
        audit.recordScoped(actorId, organizationId, clinicId, "CONSENT_GRANTED", "PatientConsent", c.getId(),
                AuditOutcome.SUCCESS, Map.of("type", type.name(), "method", method.name(), "patientId", patientId));
        return c;
    }

    public PatientConsent withdraw(String actorId, String patientId, String clinicId, String consentId, ConsentMethod method) {
        var c = consents.findByIdAndPatientIdAndClinicId(consentId, patientId, clinicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONSENT_NOT_FOUND, "Consent record not found."));
        if (c.getStatus() == PatientConsent.Status.WITHDRAWN) return c;
        c.setStatus(PatientConsent.Status.WITHDRAWN);
        c.setWithdrawnAt(Instant.now());
        c.setWithdrawnBy(actorId);
        c.setWithdrawalMethod(method);
        c = consents.save(c);
        audit.recordScoped(actorId, c.getOrganizationId(), clinicId, "CONSENT_WITHDRAWN", "PatientConsent", c.getId(),
                AuditOutcome.SUCCESS, Map.of("type", c.getType().name(), "patientId", patientId));
        return c;
    }

    public PatientConsent withdrawActive(String actorId, String patientId, String clinicId, ConsentType type, ConsentMethod method) {
        var active = consents.findFirstByPatientIdAndClinicIdAndTypeAndStatus(
                patientId, clinicId, type, PatientConsent.Status.GRANTED);
        if (active.isEmpty()) return null;
        return withdraw(actorId, patientId, clinicId, active.get().getId(), method);
    }

    public List<PatientConsent> history(String patientId, String clinicId) {
        return consents.findByPatientIdAndClinicIdOrderByGrantedAtDesc(patientId, clinicId);
    }

    /** The single check future modules call, e.g. AI routing before using patient context. */
    public boolean hasActive(String patientId, String clinicId, ConsentType type) {
        return consents.findFirstByPatientIdAndClinicIdAndTypeAndStatus(
                patientId, clinicId, type, PatientConsent.Status.GRANTED).isPresent();
    }
}
