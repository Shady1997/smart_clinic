package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.VisitType;
import com.smartclinic.clinical.service.VisitService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Booking lifecycle (SC-111 – SC-117), shared by staff and the patient portal. */
@Service
public class AppointmentService {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.reception.QueueNumbers> queueNumbers;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher events;

    /** Lets automations react (no-show follow-up, survey after the visit…). Never fails the caller. */
    private void publish(com.smartclinic.automation.AutomationTrigger trigger, Appointment a) {
        if (events == null || a == null) return;
        try {
            java.time.ZoneId zone = java.time.ZoneId.of(a.getTimezone() == null || a.getTimezone().isBlank() ? "Africa/Cairo" : a.getTimezone());
            var local = a.getStartAt().atZone(zone);
            java.util.Map<String, String> v = new java.util.HashMap<>();
            v.put("appointmentId", a.getId());
            v.put("doctorId", java.util.Objects.toString(a.getDoctorId(), ""));
            v.put("doctor", java.util.Objects.toString(a.getDoctorName(), ""));
            v.put("date", local.toLocalDate().toString());
            v.put("time", String.format("%02d:%02d", local.getHour(), local.getMinute()));
            events.publishEvent(new com.smartclinic.automation.ClinicEvent(trigger, a.getOrganizationId(), a.getClinicId(), a.getPatientId(),
                    "appt:" + a.getId(), v));
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(AppointmentService.class).warn("Automation event not published: {}", e.getClass().getSimpleName());
        }
    }
    public record StartedVisit(Appointment appointment, String visitId) {}

    private final AppointmentRepository appointments;
    private final ScheduleService schedules;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final PlatformUserRepository users;
    private final VisitService visits;
    private final AuditService audit;
    private final AppointmentNotifier notifier;
    /** Set by the prepayment handler to avoid a constructor cycle (handler → payments → handler). */
    private AppointmentPrepaymentHandler prepayments;

    void setPrepayments(AppointmentPrepaymentHandler handler) { this.prepayments = handler; }

    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.loyalty.LoyaltyService> loyalty;

    @org.springframework.beans.factory.annotation.Autowired
    void setLoyalty(org.springframework.beans.factory.ObjectProvider<com.smartclinic.loyalty.LoyaltyService> loyalty) { this.loyalty = loyalty; }

    private void withLoyalty(java.util.function.Consumer<com.smartclinic.loyalty.LoyaltyService> action) {
        var l = loyalty == null ? null : loyalty.getIfAvailable();
        if (l != null) action.accept(l);
    }

    public AppointmentService(AppointmentRepository appointments, ScheduleService schedules, PatientClinicLinkRepository links,
                              ClinicRepository clinics, PlatformUserRepository users, VisitService visits, AuditService audit,
                              AppointmentNotifier notifier) {
        this.notifier = notifier;
        this.appointments = appointments;
        this.schedules = schedules;
        this.links = links;
        this.clinics = clinics;
        this.users = users;
        this.visits = visits;
        this.audit = audit;
    }

    /** Core booking: the slot must be one of the doctor's free slots; the unique slotKey settles races. */
    public Appointment book(String actorId, String organizationId, String clinicId, String patientId, String doctorId,
                            Instant startAt, String reason, Appointment.Source source) {
        return book(actorId, organizationId, clinicId, patientId, doctorId, startAt, reason, source, false);
    }

    /** awaitingPayment: hold the slot as PENDING_PAYMENT; confirmation and notifications follow the verified payment. */
    public Appointment book(String actorId, String organizationId, String clinicId, String patientId, String doctorId,
                            Instant startAt, String reason, Appointment.Source source, boolean awaitingPayment) {
        var link = links.findByClinicIdAndPatientIdAndStatus(clinicId, patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient record was not found."));
        boolean forPatient = source == Appointment.Source.PATIENT_PORTAL;
        var slot = schedules.findSlot(clinicId, doctorId, startAt, forPatient)
                .orElseThrow(() -> unavailable(clinicId, doctorId, startAt, forPatient));
        ZoneId zone = schedules.zone(clinicId);

        var a = new Appointment();
        a.setOrganizationId(organizationId);
        a.setClinicId(clinicId);
        a.setClinicName(clinics.findById(clinicId).map(c -> c.getName()).orElse(null));
        a.setPatientId(patientId);
        a.setPatientName(link.getDemographics().getFullName());
        a.setMedicalRecordNumber(link.getMedicalRecordNumber());
        a.setDoctorId(doctorId);
        a.setDoctorName(users.findById(doctorId).map(u -> u.getDisplayName()).orElse(null));
        a.setStartAt(slot.start());
        a.setEndAt(slot.end());
        a.setTimezone(zone.getId());
        a.setReason(reason == null || reason.isBlank() ? null : reason.trim());
        a.setSource(source);
        a.setSlotKey(slotKey(doctorId, slot.start()));
        a.setBookedBy(actorId);
        if (awaitingPayment) a.setStatus(AppointmentStatus.PENDING_PAYMENT);
        try {
            a = appointments.insert(a);
        } catch (DuplicateKeyException e) {
            throw slotTaken();
        }
        audit.recordScoped(actorId, organizationId, clinicId, "APPOINTMENT_BOOKED", "Appointment", a.getId(), AuditOutcome.SUCCESS,
                Map.of("patientId", patientId, "doctorId", doctorId, "source", source.name(), "awaitingPayment", awaitingPayment));
        if (!awaitingPayment) notifier.booked(a);
        if (!awaitingPayment) publish(com.smartclinic.automation.AutomationTrigger.APPOINTMENT_BOOKED, a);
        return a;
    }

    public Appointment bookByStaff(TenantContext ctx, String patientId, String doctorId, Instant startAt, String reason) {
        return book(ctx.userId(), ctx.organizationId(), ctx.clinicId(), patientId, doctorId, startAt, reason, Appointment.Source.STAFF);
    }

    public List<Appointment> agenda(TenantContext ctx, LocalDate from, LocalDate to, String doctorId) {
        ZoneId zone = schedules.zone(ctx.clinicId());
        // Up to six weeks: the month view shows whole weeks around the month.
        if (to.isBefore(from) || from.plusDays(41).isBefore(to)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose a range of up to 6 weeks.");
        }
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        return appointments.findByClinicIdAndStartAtBetweenOrderByStartAtAsc(ctx.clinicId(), start, end).stream()
                .filter(a -> doctorId == null || doctorId.isBlank() || a.getDoctorId().equals(doctorId))
                .toList();
    }

    public List<Appointment> forPatient(TenantContext ctx, String patientId) {
        links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient record was not found."));
        return appointments.findByClinicIdAndPatientIdOrderByStartAtDesc(ctx.clinicId(), patientId);
    }

    public Appointment reschedule(TenantContext ctx, String id, Instant newStart) {
        var a = require(ctx, id);
        if (a.getStatus() != AppointmentStatus.BOOKED) throw state("Only booked appointments can be rescheduled.");
        final String doctorId = a.getDoctorId();
        var slot = schedules.findSlot(ctx.clinicId(), doctorId, newStart, false)
                .orElseThrow(() -> unavailable(ctx.clinicId(), doctorId, newStart, false));
        Instant old = a.getStartAt();
        a.setStartAt(slot.start());
        a.setEndAt(slot.end());
        a.setSlotKey(slotKey(a.getDoctorId(), slot.start()));
        try {
            a = appointments.save(a);
        } catch (DuplicateKeyException e) {
            throw slotTaken();
        }
        audit.record("APPOINTMENT_RESCHEDULED", "Appointment", id, AuditOutcome.SUCCESS, Map.of("from", old.toString(), "to", slot.start().toString()));
        notifier.rescheduled(a);
        return a;
    }

    public Appointment cancel(String actorId, Appointment a, String reason) {
        if (a.getStatus() != AppointmentStatus.BOOKED && a.getStatus() != AppointmentStatus.CHECKED_IN
                && a.getStatus() != AppointmentStatus.PENDING_PAYMENT) {
            throw state("This appointment can't be cancelled.");
        }
        boolean wasPendingPayment = a.getStatus() == AppointmentStatus.PENDING_PAYMENT;
        a.setStatus(AppointmentStatus.CANCELLED);
        a.setCancelledAt(Instant.now());
        a.setCancelledBy(actorId);
        a.setCancelReason(reason == null || reason.isBlank() ? null : reason.trim());
        a.setSlotKey(null); // frees the slot
        a = appointments.save(a);
        audit.recordScoped(actorId, a.getOrganizationId(), a.getClinicId(), "APPOINTMENT_CANCELLED", "Appointment", a.getId(),
                AuditOutcome.SUCCESS, Map.of());
        if (!wasPendingPayment) notifier.cancelled(a, actorId);
        if (!wasPendingPayment) publish(com.smartclinic.automation.AutomationTrigger.APPOINTMENT_CANCELLED, a);
        if (prepayments != null) prepayments.onAppointmentCancelled(a, actorId);
        final Appointment cancelled = a;
        withLoyalty(l -> l.reverseForCancelledAppointment(cancelled, actorId));
        return a;
    }

    public Appointment cancelByStaff(TenantContext ctx, String id, String reason) {
        return cancel(ctx.userId(), require(ctx, id), reason);
    }

    public Appointment checkIn(TenantContext ctx, String id) {
        var a = require(ctx, id);
        if (a.getStatus() != AppointmentStatus.BOOKED) throw state("Only booked appointments can be checked in.");
        a.setStatus(AppointmentStatus.CHECKED_IN);
        a.setCheckedInAt(Instant.now());
        var qn = queueNumbers == null ? null : queueNumbers.getIfAvailable();
        if (qn != null && a.getQueueNumber() == null) a.setQueueNumber(qn.next(a));
        a = appointments.save(a);
        audit.record("APPOINTMENT_CHECKED_IN", "Appointment", id, AuditOutcome.SUCCESS, Map.of());
        return a;
    }

    public Appointment noShow(TenantContext ctx, String id) {
        var a = require(ctx, id);
        if (a.getStatus() != AppointmentStatus.BOOKED) throw state("Only booked appointments can be marked as no-show.");
        if (a.getStartAt().isAfter(Instant.now())) throw state("The appointment time hasn't come yet.");
        a.setStatus(AppointmentStatus.NO_SHOW);
        a.setSlotKey(null);
        a = appointments.save(a);
        audit.record("APPOINTMENT_NO_SHOW", "Appointment", id, AuditOutcome.SUCCESS, Map.of());
        publish(com.smartclinic.automation.AutomationTrigger.APPOINTMENT_NO_SHOW, a);
        return a;
    }

    /** Opens a draft visit for the patient and completes the appointment (doctor only, via controller permission). */
    public StartedVisit startVisit(TenantContext ctx, String id) {
        var a = require(ctx, id);
        if (a.getStatus() != AppointmentStatus.BOOKED && a.getStatus() != AppointmentStatus.CHECKED_IN) {
            throw state("A visit can only be started from a booked or checked-in appointment.");
        }
        var visit = visits.start(ctx, a.getPatientId(), VisitType.NEW_PROBLEM, a.getReason(), Instant.now());
        a.setStatus(AppointmentStatus.COMPLETED);
        a.setVisitId(visit.getId());
        a = appointments.save(a);
        audit.record("APPOINTMENT_VISIT_STARTED", "Appointment", id, AuditOutcome.SUCCESS, Map.of("visitId", visit.getId()));
        final Appointment done = a;
        withLoyalty(l -> l.earnForVisit(done, ctx.userId()));
        publish(com.smartclinic.automation.AutomationTrigger.APPOINTMENT_COMPLETED, a);
        return new StartedVisit(a, visit.getId());
    }

    Appointment require(TenantContext ctx, String id) {
        return appointments.findByIdAndClinicId(id, ctx.clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND, "Appointment not found."));
    }

    static String slotKey(String doctorId, Instant start) {
        return doctorId + "|" + start.getEpochSecond();
    }


    /** A time on the schedule grid that is no longer free was just taken (409); anything else isn't bookable (400). */
    private BusinessException unavailable(String clinicId, String doctorId, Instant start, boolean forPatient) {
        if (schedules.isOnGrid(clinicId, doctorId, start, forPatient)) {
            return new BusinessException(ErrorCode.SLOT_TAKEN, "Someone just booked that time. Choose another slot.");
        }
        return new BusinessException(ErrorCode.SLOT_NOT_AVAILABLE, "That time isn't available. Choose one of the free slots.");
    }

    private static BusinessException slotTaken() {
        return new BusinessException(ErrorCode.SLOT_TAKEN, "Someone just booked that time. Choose another slot.");
    }

    private static BusinessException state(String m) {
        return new BusinessException(ErrorCode.APPOINTMENT_STATE, m);
    }
}
