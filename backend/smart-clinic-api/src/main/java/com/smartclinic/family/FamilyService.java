package com.smartclinic.family;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.domain.Patient;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

@Service
public class FamilyService {
    public record LinkInput(String guardianPatientId, GuardianLink.Relationship relationship) {}
    public record Dependent(String patientId, String name, String clinicId, String clinicName, GuardianLink.Relationship relationship,
                            List<Appointment> upcoming) {}

    private final MongoTemplate mongo;
    private final PatientClinicLinkRepository links;
    private final PatientRepository patients;
    private final ClinicRepository clinics;
    private final AuditService audit;

    public FamilyService(MongoTemplate mongo, PatientClinicLinkRepository links, PatientRepository patients, ClinicRepository clinics, AuditService audit) {
        this.mongo = mongo;
        this.links = links;
        this.patients = patients;
        this.clinics = clinics;
        this.audit = audit;
    }

    public List<GuardianLink> guardiansOf(TenantContext ctx, String patientId) {
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId).and("active").is(true)), GuardianLink.class);
    }

    public GuardianLink add(TenantContext ctx, String patientId, LinkInput in) {
        if (in.relationship() == null) throw invalid("Choose the relationship.");
        if (patientId.equals(in.guardianPatientId())) throw invalid("A patient can't be their own guardian.");
        var dependent = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE").orElseThrow(FamilyService::notFound);
        var guardian = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), in.guardianPatientId(), "ACTIVE").orElseThrow(FamilyService::notFound);
        Patient gp = patients.findById(in.guardianPatientId()).orElseThrow(FamilyService::notFound);
        if (gp.getPlatformUserId() == null) {
            throw invalid("The guardian needs the Smart Clinic app first: ask them to sign up and connect to this clinic.");
        }
        GuardianLink l = mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("guardianPatientId").is(in.guardianPatientId())), GuardianLink.class);
        if (l == null) l = new GuardianLink();
        l.setOrganizationId(ctx.organizationId());
        l.setClinicId(ctx.clinicId());
        l.setPatientId(patientId);
        l.setPatientName(dependent.getDemographics().getFullName());
        l.setGuardianPatientId(in.guardianPatientId());
        l.setGuardianName(guardian.getDemographics().getFullName());
        l.setGuardianUserId(gp.getPlatformUserId());
        l.setRelationship(in.relationship());
        l.setActive(true);
        try {
            l = mongo.save(l);
        } catch (DuplicateKeyException e) {
            throw invalid("This guardian is already linked.");
        }
        audit.record("GUARDIAN_LINKED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("guardianPatientId", in.guardianPatientId(), "relationship", in.relationship().name()));
        return l;
    }

    public void remove(TenantContext ctx, String patientId, String linkId) {
        GuardianLink l = mongo.findOne(new Query(Criteria.where("_id").is(linkId).and("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)), GuardianLink.class);
        if (l == null) throw notFound();
        l.setActive(false);
        mongo.save(l);
        audit.record("GUARDIAN_UNLINKED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("guardianPatientId", l.getGuardianPatientId()));
    }

    /** Portal: the people this account looks after, with their next appointments. */
    public List<Dependent> myFamily(String userId) {
        List<GuardianLink> mine = mongo.find(new Query(Criteria.where("guardianUserId").is(userId).and("active").is(true)), GuardianLink.class);
        List<Dependent> out = new ArrayList<>();
        for (GuardianLink l : mine) {
            List<Appointment> upcoming = mongo.find(new Query(Criteria.where("clinicId").is(l.getClinicId()).and("patientId").is(l.getPatientId())
                    .and("startAt").gte(Instant.now()).and("status").in(AppointmentStatus.BOOKED, AppointmentStatus.PENDING_PAYMENT))
                    .with(Sort.by("startAt")).limit(5), Appointment.class);
            String clinicName = clinics.findById(l.getClinicId()).map(c -> c.getName()).orElse(null);
            out.add(new Dependent(l.getPatientId(), l.getPatientName(), l.getClinicId(), clinicName, l.getRelationship(), upcoming));
        }
        return out;
    }

    /** For booking on behalf of a dependent: the dependent's record, if this account is their guardian in that clinic. */
    public Patient requireDependent(String userId, String clinicId, String patientId) {
        if (!isGuardian(userId, clinicId, patientId)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You can only book for family members the clinic has linked to your account.");
        }
        return patients.findById(patientId).orElseThrow(FamilyService::notFound);
    }

    public boolean isGuardian(String userId, String clinicId, String patientId) {
        return mongo.exists(new Query(Criteria.where("guardianUserId").is(userId).and("clinicId").is(clinicId)
                .and("patientId").is(patientId).and("active").is(true)), GuardianLink.class);
    }

    private static BusinessException notFound() { return new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient record was not found."); }
    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
