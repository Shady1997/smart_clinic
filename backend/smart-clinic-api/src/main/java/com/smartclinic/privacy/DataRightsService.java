package com.smartclinic.privacy;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.appointments.service.AppointmentService;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.chat.domain.ChatStatus;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.domain.VisitStatus;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.followup.FollowUpPlan;
import com.smartclinic.identity.domain.UserStatus;
import com.smartclinic.identity.domain.UserType;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.identity.repo.RefreshTokenRepository;
import com.smartclinic.patients.domain.Patient;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.prescriptions.PrescriptionService;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Patients' data rights on the platform (Egypt PDPL 151/2020, KSA PDPL and similar):
 * - right of access: a full JSON export of everything held about them across connected clinics;
 * - deletion: the platform account and portal data are removed. Medical records created by clinics are
 *   kept by those clinics, which are the controllers of that record and are legally required to retain it;
 *   the patient's link to the platform account is removed. Deletion is processed by a platform administrator.
 */
@Service
public class DataRightsService {
    private final MongoTemplate mongo;
    private final PlatformUserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PatientRepository patients;
    private final AppointmentRepository appointments;
    private final AppointmentService appointmentService;
    private final PrescriptionService prescriptions;
    private final DataRequestRepository requests;
    private final AuditService audit;

    public DataRightsService(MongoTemplate mongo, PlatformUserRepository users, RefreshTokenRepository refreshTokens, PatientRepository patients,
                             AppointmentRepository appointments, AppointmentService appointmentService, PrescriptionService prescriptions,
                             DataRequestRepository requests, AuditService audit) {
        this.mongo = mongo;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.patients = patients;
        this.appointments = appointments;
        this.appointmentService = appointmentService;
        this.prescriptions = prescriptions;
        this.requests = requests;
        this.audit = audit;
    }

    // ===================== access (export) =====================

    public Map<String, Object> export(String userId) {
        var user = users.findById(userId).orElseThrow();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", Instant.now().toString());
        out.put("format", "Smart Clinic personal data export v1");
        out.put("note", "Medical records shown here were written by your clinics. Files (scans, reports) can be obtained from each clinic.");
        out.put("account", Map.of("email", user.getEmail(), "name", Objects.toString(user.getDisplayName(), ""),
                "language", Objects.toString(user.getPreferredLanguage(), ""), "createdAt", String.valueOf(user.getCreatedAt()),
                "twoStepVerification", user.isMfaEnabled()));
        var patient = patients.findByPlatformUserId(userId).orElse(null);
        if (patient != null) {
            String pid = patient.getId();
            var id = patient.getIdentity();
            Map<String, Object> profile = new LinkedHashMap<>();
            var self = patient.getSelfProfile();
            profile.put("fullName", self == null ? null : self.getFullName());
            profile.put("phone", self == null ? null : self.getPhone());
            profile.put("email", self == null ? null : self.getEmail());
            profile.put("city", self == null ? null : self.getCity());
            profile.put("dateOfBirth", id.getDateOfBirth() == null ? null : id.getDateOfBirth().toString());
            profile.put("gender", id.getGender() == null ? null : id.getGender().name());
            profile.put("nationalId", id.getNationalIdLast4() == null ? null : "•••• " + id.getNationalIdLast4());
            out.put("patientProfile", profile);
            out.put("clinicConnections", list("patient_clinic_links", Criteria.where("patientId").is(pid),
                    "clinicId", "medicalRecordNumber", "status", "createdAt", "demographics"));
            out.put("consents", list("patient_consents", Criteria.where("patientId").is(pid),
                    "clinicId", "type", "status", "method", "policyVersion", "grantedAt", "withdrawnAt", "createdAt"));
            out.put("appointments", appointments.findByPatientIdOrderByStartAtDesc(pid).stream().map(a -> Map.of(
                    "clinic", Objects.toString(a.getClinicName(), ""), "doctor", Objects.toString(a.getDoctorName(), ""),
                    "startAt", a.getStartAt().toString(), "status", a.getStatus().name(), "reason", Objects.toString(a.getReason(), ""))).toList());
            out.put("visits", mongo.find(new Query(Criteria.where("patientId").is(pid).and("status").is(VisitStatus.FINALIZED))
                    .with(Sort.by(Sort.Direction.DESC, "visitDate")), MedicalVisit.class).stream().map(v -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("clinicId", v.getClinicId());
                        m.put("doctor", v.getDoctorName());
                        m.put("date", String.valueOf(v.getVisitDate()));
                        m.put("chiefComplaint", v.getContent().getChiefComplaint());
                        m.put("assessment", v.getContent().getAssessment());
                        m.put("diagnoses", v.getContent().getDiagnoses());
                        m.put("plan", v.getContent().getPlan());
                        m.put("vitals", v.getContent().getVitals());
                        return m;
                    }).toList());
            out.put("history", list("history_entries", Criteria.where("patientId").is(pid).and("status").is("ACTIVE"),
                    "clinicId", "category", "title", "severity", "reaction", "details", "onsetDate", "createdAt"));
            out.put("prescriptions", prescriptions.forPatientUser(userId));
            out.put("documents", list("medical_documents", Criteria.where("patientId").is(pid).and("status").is("ACTIVE"),
                    "clinicId", "title", "documentType", "takenOn", "originalFileName", "createdAt"));
            out.put("examOrders", list("exam_orders", Criteria.where("patientId").is(pid),
                    "clinicId", "category", "testName", "status", "orderedAt", "resultSummary", "resultedAt"));
        }
        out.put("urgentChats", mongo.find(new Query(Criteria.where("patientUserId").is(userId)), com.smartclinic.chat.domain.ChatSession.class).stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("doctor", s.getDoctorName());
            m.put("clinic", s.getClinicName());
            m.put("status", s.getStatus().name());
            m.put("summary", s.getSummary());
            m.put("messages", list("chat_messages", Criteria.where("sessionId").is(s.getId()), "sender", "text", "systemKey", "createdAt"));
            return m;
        }).toList());
        out.put("followUps", mongo.find(new Query(Criteria.where("patientUserId").is(userId)), FollowUpPlan.class).stream().map(f -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("doctor", f.getDoctorName());
            m.put("instructions", f.getInstructionItems());
            m.put("checkIns", f.getCheckIns());
            m.put("messages", list("followup_messages", Criteria.where("planId").is(f.getId()), "sender", "kind", "text", "key", "createdAt"));
            return m;
        }).toList());
        out.put("payments", list("payment_transactions", Criteria.where("payerUserId").is(userId),
                "clinicName", "purpose", "amountMinor", "currency", "status", "refundedMinor", "paidAt", "createdAt"));
        audit.recordAs(userId, "PERSONAL_DATA_EXPORTED", "PlatformUser", userId, AuditOutcome.SUCCESS, Map.of());
        return out;
    }

    private List<Map<String, Object>> list(String collection, Criteria c, String... fields) {
        Query q = new Query(c).limit(5000);
        q.fields().include(fields).exclude("_id");
        List<Map<String, Object>> out = new ArrayList<>();
        mongo.find(q, Map.class, collection).forEach(m -> {
            @SuppressWarnings("unchecked") Map<String, Object> mm = (Map<String, Object>) m;
            Map<String, Object> clean = new LinkedHashMap<>();
            mm.forEach((k, v) -> clean.put(k, v instanceof Date d ? d.toInstant().toString() : v));
            out.add(clean);
        });
        return out;
    }

    // ===================== deletion =====================

    public DataRequest requestDeletion(String userId, String reason) {
        if (requests.findFirstByUserIdAndStatus(userId, DataRequest.Status.PENDING).isPresent()) {
            throw new BusinessException(ErrorCode.DATA_REQUEST_EXISTS, "You already have a deletion request in progress.");
        }
        var user = users.findById(userId).orElseThrow();
        var r = new DataRequest();
        r.setUserId(userId);
        r.setUserType(user.getUserType().name());
        r.setReason(reason == null || reason.isBlank() ? null : reason.trim());
        r.setCreatedAt(Instant.now());
        r.setDueBy(Instant.now().plus(Duration.ofDays(30)));
        r = requests.insert(r);
        audit.recordAs(userId, "ACCOUNT_DELETION_REQUESTED", "DataRequest", r.getId(), AuditOutcome.SUCCESS, Map.of());
        return r;
    }

    /** The person changed their mind before the platform processed the request. */
    public DataRequest cancelDeletion(String userId) {
        var r = requests.findFirstByUserIdAndStatus(userId, DataRequest.Status.PENDING)
                .orElseThrow(() -> new BusinessException(ErrorCode.DATA_REQUEST_NOT_FOUND, "You have no deletion request in progress."));
        r.setStatus(DataRequest.Status.CANCELLED);
        r.setProcessedAt(Instant.now());
        r.setProcessedBy(userId);
        audit.recordAs(userId, "ACCOUNT_DELETION_CANCELLED", "DataRequest", r.getId(), AuditOutcome.SUCCESS, Map.of());
        return requests.save(r);
    }

    public List<DataRequest> myRequests(String userId) { return requests.findTop20ByUserIdOrderByCreatedAtDesc(userId); }

    public List<DataRequest> pending() { return requests.findTop100ByStatusOrderByCreatedAtAsc(DataRequest.Status.PENDING); }

    public DataRequest reject(String id, String adminId, String note) {
        var r = pendingRequest(id);
        r.setStatus(DataRequest.Status.REJECTED);
        r.setProcessedAt(Instant.now());
        r.setProcessedBy(adminId);
        r.setAdminNote(requireNote(note));
        audit.recordScoped(adminId, null, null, "ADMIN_DATA_REQUEST_REJECTED", "DataRequest", id, AuditOutcome.SUCCESS, Map.of("reason", r.getAdminNote()));
        return requests.save(r);
    }

    /**
     * Deletes the platform account. Staff accounts that still own an organization can't be deleted until
     * ownership is transferred (the request should be rejected with that explanation).
     */
    public DataRequest complete(String id, String adminId, String note) {
        var r = pendingRequest(id);
        String n = requireNote(note);
        var user = users.findById(r.getUserId()).orElseThrow();
        if (user.getUserType() != UserType.PATIENT
                && mongo.exists(new Query(Criteria.where("ownerUserId").is(user.getId())), com.smartclinic.tenancy.domain.Organization.class)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This person still owns an organization. Ownership must be transferred first.");
        }
        Instant now = Instant.now();
        var patient = patients.findByPlatformUserId(user.getId()).orElse(null);
        if (patient != null) {
            // Future appointments are cancelled (prepayments are refunded by the normal cancellation policy).
            for (Appointment a : appointments.findByPatientIdOrderByStartAtDesc(patient.getId())) {
                if (a.getStartAt().isAfter(now) && (a.getStatus() == AppointmentStatus.BOOKED || a.getStatus() == AppointmentStatus.PENDING_PAYMENT)) {
                    appointmentService.cancel(adminId, a, "Patient account deleted");
                }
            }
            mongo.updateMulti(new Query(Criteria.where("patientUserId").is(user.getId()).and("status").is(ChatStatus.ACTIVE)),
                    new Update().set("status", ChatStatus.CLOSED).set("closedAt", now).set("closedBy", "account-deleted"), "chat_sessions");
            mongo.updateMulti(new Query(Criteria.where("patientUserId").is(user.getId()).and("status").is(FollowUpPlan.Status.ACTIVE)),
                    new Update().set("status", FollowUpPlan.Status.ENDED).set("endedAt", now).set("endedBy", "account-deleted"), FollowUpPlan.class);
            // Clinic records stay with the clinics; only the link to the deleted account is removed.
            mongo.updateFirst(new Query(Criteria.where("_id").is(patient.getId())), new Update().unset("platformUserId"), Patient.class);
        }
        mongo.remove(new Query(Criteria.where("recipientUserId").is(user.getId())), "notifications");
        mongo.remove(new Query(Criteria.where("_id").is(user.getId())), "notification_preferences");
        refreshTokens.findByUserIdAndRevokedAtIsNull(user.getId()).forEach(t -> { t.setRevokedAt(now); refreshTokens.save(t); });

        user.setEmail("deleted-" + user.getId() + "@deleted.invalid");
        user.setDisplayName("Deleted user");
        user.setPhone(null);
        user.setPasswordHash(Tokens.sha256(Tokens.newToken()));   // can never sign in again
        user.setMfaEnabled(false);
        user.setMfaSecretEncrypted(null);
        user.setMfaPendingSecretEncrypted(null);
        user.setMfaRecoveryCodeHashes(new ArrayList<>());
        user.setPlatformAdmin(false);
        user.setStatus(UserStatus.DEACTIVATED);
        users.save(user);

        r.setStatus(DataRequest.Status.COMPLETED);
        r.setProcessedAt(now);
        r.setProcessedBy(adminId);
        r.setAdminNote(n);
        audit.recordScoped(adminId, null, null, "ADMIN_ACCOUNT_DELETED", "DataRequest", id, AuditOutcome.SUCCESS, Map.of("userType", r.getUserType()));
        return requests.save(r);
    }

    private DataRequest pendingRequest(String id) {
        var r = requests.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.DATA_REQUEST_NOT_FOUND, "Request not found."));
        if (r.getStatus() != DataRequest.Status.PENDING) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This request has already been handled.");
        return r;
    }

    private static String requireNote(String note) {
        if (note == null || note.trim().length() < 5) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Add a note (at least 5 characters).");
        return note.trim();
    }
}
