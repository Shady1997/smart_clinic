package com.smartclinic.prescriptions;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.clinical.service.VisitService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.medications.MedicationService;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.patients.service.ClinicSequenceService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/** Epic 10 prescriptions: assistants and doctors draft; only a doctor (PRESCRIPTION_APPROVE) finalizes. */
@Service
public class PrescriptionService {
    public record ItemInput(String medicationId, String displayName, String dose, String route, String frequency, String duration,
                            String quantity, String instructions, boolean asNeeded) {}


    public record AckInput(String code, String reason) {}

    static final int MAX_ITEMS = 20;

    private final PrescriptionRepository prescriptions;
    private final PrescriptionSafetyService safety;
    private final MedicationService medications;
    private final VisitService visits;
    private final ClinicalAccess access;
    private final PatientClinicLinkRepository links;
    private final PatientRepository patients;
    private final ClinicRepository clinics;
    private final ClinicSequenceService sequences;
    private final NotificationService notifications;
    private final AuditService audit;

    public PrescriptionService(PrescriptionRepository prescriptions, PrescriptionSafetyService safety, MedicationService medications,
                               VisitService visits, ClinicalAccess access, PatientClinicLinkRepository links, PatientRepository patients,
                               ClinicRepository clinics, ClinicSequenceService sequences, NotificationService notifications, AuditService audit) {
        this.prescriptions = prescriptions;
        this.safety = safety;
        this.medications = medications;
        this.visits = visits;
        this.access = access;
        this.links = links;
        this.patients = patients;
        this.clinics = clinics;
        this.sequences = sequences;
        this.notifications = notifications;
        this.audit = audit;
    }

    public Prescription create(TenantContext ctx, String visitId) {
        var visit = visits.get(ctx, visitId);
        var link = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), visit.getPatientId(), "ACTIVE").orElseThrow();
        var patient = patients.findById(visit.getPatientId()).orElseThrow();
        var clinic = clinics.findByIdAndOrganizationId(ctx.clinicId(), ctx.organizationId()).orElseThrow();
        var p = new Prescription();
        p.setOrganizationId(ctx.organizationId());
        p.setClinicId(ctx.clinicId());
        p.setClinicName(clinic.getName());
        p.setClinicPhone(clinic.getContact() == null ? null : clinic.getContact().getPhone());
        p.setClinicCity(clinic.getAddress() == null ? null : clinic.getAddress().getCity());
        p.setPatientId(visit.getPatientId());
        p.setPatientName(link.getDemographics().getFullName());
        p.setMedicalRecordNumber(link.getMedicalRecordNumber());
        p.setPatientDateOfBirth(patient.getIdentity().getDateOfBirth());
        p.setPatientGender(patient.getIdentity().getGender() == null ? null : patient.getIdentity().getGender().name());
        p.setVisitId(visitId);
        p.setCreatedByName(access.displayName(ctx.userId()));
        p.setPrescriptionNumber(String.format("RX-%06d", sequences.next(ctx.clinicId(), "rx")));
        p.setSafety(safety.check(clinic.getCountryCode(), ctx.clinicId(), p.getPatientId(), List.of(), null));
        p = prescriptions.save(p);
        audit.record("PRESCRIPTION_DRAFTED", "Prescription", p.getId(), AuditOutcome.SUCCESS, Map.of("visitId", visitId));
        return p;
    }

    public Prescription update(TenantContext ctx, String id, List<ItemInput> items, String notes, Long version) {
        var p = require(ctx, id);
        if (p.getStatus() != Prescription.Status.DRAFT) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_NOT_EDITABLE, "This prescription is finalized. Cancel it and write a new one to change it.");
        }
        if (version != null && !version.equals(p.getVersion())) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT, "This prescription was changed elsewhere. Reload and try again.");
        }
        if (items == null) items = List.of();
        if (items.size() > MAX_ITEMS) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "A prescription can have up to " + MAX_ITEMS + " items.");
        String country = country(ctx);
        Map<String, Prescription.Item> previous = new HashMap<>();
        p.getItems().forEach(i -> previous.put(i.getMedicationId() == null ? "free:" + i.getDisplayName() : i.getMedicationId(), i));

        List<Prescription.Item> out = new ArrayList<>();
        for (ItemInput in : items) {
            var it = new Prescription.Item();
            if (in.medicationId() != null && !in.medicationId().isBlank()) {
                var m = medications.get(country, in.medicationId());
                var prev = previous.get(m.getId());
                it.setId(prev != null ? prev.getId() : UUID.randomUUID().toString());
                it.setMedicationId(m.getId());
                it.setDisplayName(m.getBrandName());
                it.setIngredients(m.getIngredients());
                it.setForm(m.getForm());
                it.setStrength(m.getStrength());
                it.setVerified(true);
                it.setControlled(m.isControlled());
                if (blank(in.route()) && m.getDefaultRoute() != null) it.setRoute(m.getDefaultRoute());
            } else {
                if (blank(in.displayName())) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Each item needs a medicine.");
                var prev = previous.get("free:" + in.displayName().trim());
                it.setId(prev != null ? prev.getId() : UUID.randomUUID().toString());
                it.setDisplayName(in.displayName().trim());
                it.setVerified(false);
            }
            var prevItem = previous.get(it.getMedicationId() != null ? it.getMedicationId() : "free:" + it.getDisplayName());
            if (prevItem != null) {
                it.setSource(prevItem.getSource());
                it.setAiSuggestionId(prevItem.getAiSuggestionId());
            }
            it.setDose(trim(in.dose()));
            if (!blank(in.route())) it.setRoute(in.route().trim());
            it.setFrequency(trim(in.frequency()));
            it.setDuration(trim(in.duration()));
            it.setQuantity(trim(in.quantity()));
            it.setInstructions(trim(in.instructions()));
            it.setAsNeeded(in.asNeeded());
            out.add(it);
        }
        p.setItems(out);
        p.setNotes(trim(notes));
        p.setSafety(safety.check(country, ctx.clinicId(), p.getPatientId(), out, p.getId()));
        p = prescriptions.save(p);
        audit.record("PRESCRIPTION_DRAFT_SAVED", "Prescription", id, AuditOutcome.SUCCESS, Map.of("items", out.size()));
        return p;
    }

    /**
     * Adds a catalogue medicine to a draft (used when a doctor accepts an AI medication suggestion).
     * Dosing fields are left empty on purpose: the clinician must set them before finalizing.
     */
    public Prescription addItem(TenantContext ctx, String id, String medicationId, String aiSuggestionId) {
        var p = require(ctx, id);
        if (p.getStatus() != Prescription.Status.DRAFT) throw new BusinessException(ErrorCode.PRESCRIPTION_NOT_EDITABLE, "This prescription is finalized.");
        List<ItemInput> inputs = new ArrayList<>(p.getItems().stream().map(i -> new ItemInput(i.getMedicationId(),
                i.getMedicationId() == null ? i.getDisplayName() : null, i.getDose(), i.getRoute(), i.getFrequency(), i.getDuration(),
                i.getQuantity(), i.getInstructions(), i.isAsNeeded())).toList());
        if (p.getItems().stream().noneMatch(i -> medicationId.equals(i.getMedicationId()))) {
            inputs.add(new ItemInput(medicationId, null, null, null, null, null, null, null, false));
        }
        var updated = update(ctx, id, inputs, p.getNotes(), p.getVersion());
        if (aiSuggestionId != null) {
            updated.getItems().stream().filter(i -> medicationId.equals(i.getMedicationId()) && "CLINICIAN".equals(i.getSource())
                    && i.getDose() == null).forEach(i -> { i.setSource("AI_SUGGESTED"); i.setAiSuggestionId(aiSuggestionId); });
            updated = prescriptions.save(updated);
        }
        return updated;
    }

    /** The visit's open draft, or a new one. */
    public Prescription draftForVisit(TenantContext ctx, String visitId) {
        return prescriptions.findByClinicIdAndVisitIdOrderByCreatedAtDesc(ctx.clinicId(), visitId).stream()
                .filter(x -> x.getStatus() == Prescription.Status.DRAFT).findFirst().orElseGet(() -> create(ctx, visitId));
    }

    /**
     * Doctor approval. Re-runs every safety check server-side; each BLOCKING alert needs an explicit
     * acknowledgement with a reason, otherwise the request is refused with the alerts in the response.
     */
    public Prescription finalizePrescription(TenantContext ctx, String id, List<AckInput> acks, Long version) {
        var p = require(ctx, id);
        if (p.getStatus() != Prescription.Status.DRAFT) throw new BusinessException(ErrorCode.PRESCRIPTION_NOT_EDITABLE, "This prescription is already " + p.getStatus().name().toLowerCase() + ".");
        if (version != null && !version.equals(p.getVersion())) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT, "This prescription was changed elsewhere. Reload and try again.");
        }
        if (p.getItems().isEmpty()) throw new BusinessException(ErrorCode.PRESCRIPTION_INCOMPLETE, "Add at least one medicine.");
        List<String> incomplete = p.getItems().stream()
                .filter(i -> blank(i.getDose()) || blank(i.getRoute()) || blank(i.getFrequency()) || blank(i.getDuration()))
                .map(Prescription.Item::getDisplayName).toList();
        if (!incomplete.isEmpty()) {
            throw new BusinessException(ErrorCode.PRESCRIPTION_INCOMPLETE, "Set dose, route, frequency and duration for every medicine.",
                    Map.of("items", incomplete));
        }
        var fresh = safety.check(country(ctx), ctx.clinicId(), p.getPatientId(), p.getItems(), p.getId());
        Map<String, String> given = new HashMap<>();
        if (acks != null) acks.forEach(a -> { if (a.code() != null && a.reason() != null && a.reason().trim().length() >= 3) given.put(a.code(), a.reason().trim()); });
        List<Prescription.Alert> missing = fresh.getAlerts().stream()
                .filter(a -> "BLOCKING".equals(a.getLevel()) && !given.containsKey(a.getCode())).toList();
        if (!missing.isEmpty()) {
            p.setSafety(fresh);
            prescriptions.save(p);
            audit.record("PRESCRIPTION_FINALIZE", "Prescription", id, AuditOutcome.DENIED, Map.of("unacknowledged", missing.size()));
            throw new BusinessException(ErrorCode.SAFETY_ACKNOWLEDGEMENT_REQUIRED,
                    "Review the safety alerts and give a reason for each one before finalizing.", Map.of("alerts", missing));
        }
        List<Prescription.Acknowledgement> recorded = new ArrayList<>();
        for (var a : fresh.getAlerts()) {
            if (!"BLOCKING".equals(a.getLevel())) continue;
            var ack = new Prescription.Acknowledgement();
            ack.setCode(a.getCode());
            ack.setType(a.getType());
            ack.setReason(given.get(a.getCode()));
            ack.setBy(ctx.userId());
            ack.setAt(Instant.now());
            recorded.add(ack);
        }
        p.setSafety(fresh);
        p.setAcknowledgements(recorded);
        p.setStatus(Prescription.Status.FINALIZED);
        p.setFinalizedAt(Instant.now());
        p.setFinalizedBy(ctx.userId());
        p.setFinalizedByName(access.displayName(ctx.userId()));
        p = prescriptions.save(p);
        audit.record("PRESCRIPTION_FINALIZED", "Prescription", id, AuditOutcome.SUCCESS,
                Map.of("items", p.getItems().size(), "acknowledgedAlerts", recorded.size(), "demoData", fresh.isDemoData()));
        String patientUser = patients.findById(p.getPatientId()).map(x -> x.getPlatformUserId()).orElse(null);
        notifications.notify(patientUser, NotificationType.PRESCRIPTION_READY, null, null,
                Map.of("doctor", Objects.toString(p.getFinalizedByName(), ""), "clinic", Objects.toString(p.getClinicName(), "")),
                "/me/prescriptions/" + p.getId());
        return p;
    }

    public Prescription cancel(TenantContext ctx, String id, String reason, boolean canCancelFinalized) {
        var p = require(ctx, id);
        if (p.getStatus() == Prescription.Status.CANCELLED) return p;
        if (p.getStatus() == Prescription.Status.FINALIZED && !canCancelFinalized) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only a doctor can cancel a finalized prescription.");
        }
        if (p.getStatus() == Prescription.Status.FINALIZED && blank(reason)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Give a reason for cancelling a finalized prescription.");
        }
        p.setStatus(Prescription.Status.CANCELLED);
        p.setCancelledAt(Instant.now());
        p.setCancelledBy(ctx.userId());
        p.setCancelReason(trim(reason));
        p = prescriptions.save(p);
        audit.record("PRESCRIPTION_CANCELLED", "Prescription", id, AuditOutcome.SUCCESS, Map.of());
        return p;
    }

    public Prescription get(TenantContext ctx, String id) {
        var p = require(ctx, id);
        audit.record("PRESCRIPTION_VIEWED", "Prescription", id, AuditOutcome.SUCCESS, Map.of());
        return p;
    }

    public List<Prescription> forVisit(TenantContext ctx, String visitId) {
        visits.get(ctx, visitId);
        return prescriptions.findByClinicIdAndVisitIdOrderByCreatedAtDesc(ctx.clinicId(), visitId);
    }

    public List<Prescription> forPatient(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        return prescriptions.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId);
    }

    // ---- patient portal: only finalized/cancelled, without internal safety details ----

    public List<Prescription> forPatientUser(String userId) {
        return patients.findByPlatformUserId(userId)
                .map(p -> prescriptions.findByPatientIdAndStatusInOrderByFinalizedAtDesc(p.getId(),
                        List.of(Prescription.Status.FINALIZED, Prescription.Status.CANCELLED)))
                .orElse(List.of()).stream().map(PrescriptionService::patientView).toList();
    }

    public Prescription forPatientUser(String userId, String id) {
        var patient = patients.findByPlatformUserId(userId).orElseThrow(PrescriptionService::notFound);
        var p = prescriptions.findByIdAndPatientId(id, patient.getId())
                .filter(x -> x.getStatus() != Prescription.Status.DRAFT).orElseThrow(PrescriptionService::notFound);
        return patientView(p);
    }

    private static Prescription patientView(Prescription p) {
        p.setSafety(null);
        p.setAcknowledgements(List.of());
        return p;
    }

    private Prescription require(TenantContext ctx, String id) {
        var p = prescriptions.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(PrescriptionService::notFound);
        access.requirePatient(ctx, p.getPatientId());
        return p;
    }

    private String country(TenantContext ctx) {
        return clinics.findById(ctx.clinicId()).map(c -> c.getCountryCode()).orElse(ctx.countryCode());
    }

    private static BusinessException notFound() { return new BusinessException(ErrorCode.PRESCRIPTION_NOT_FOUND, "Prescription not found."); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String trim(String s) { return blank(s) ? null : s.trim(); }
}
