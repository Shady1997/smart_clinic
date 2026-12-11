package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentStatus;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.payments.service.PaymentPurposeHandler;
import com.smartclinic.payments.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Links online prepayments to appointments:
 * paid → confirm (or, if the hold already expired, re-take the slot or refund automatically);
 * failed/expired → release the held slot; cancellation → refund per the doctor's cut-off rule.
 */
@Component
public class AppointmentPrepaymentHandler implements PaymentPurposeHandler {
    private static final Logger log = LoggerFactory.getLogger(AppointmentPrepaymentHandler.class);

    private final AppointmentRepository appointments;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.loyalty.LoyaltyService> loyalty;
    private final AppointmentNotifier notifier;
    private final ScheduleService schedules;
    private final ObjectProvider<PaymentService> payments;
    private final NotificationService notifications;
    private final PatientRepository patients;
    private final AuditService audit;

    public AppointmentPrepaymentHandler(AppointmentRepository appointments, AppointmentNotifier notifier, ScheduleService schedules,
                                        ObjectProvider<PaymentService> payments, NotificationService notifications,
                                        PatientRepository patients, AuditService audit, AppointmentService appointmentService) {
        this.appointments = appointments;
        this.notifier = notifier;
        this.schedules = schedules;
        this.payments = payments;
        this.notifications = notifications;
        this.patients = patients;
        this.audit = audit;
        appointmentService.setPrepayments(this);
    }

    @Override public PaymentPurpose purpose() { return PaymentPurpose.APPOINTMENT_PREPAYMENT; }

    @Override
    public void onPaid(PaymentTransaction p, boolean afterExpiry) {
        Appointment a = appointments.findById(p.getReferenceId()).orElse(null);
        if (a == null) return;
        if (a.getStatus() == AppointmentStatus.PENDING_PAYMENT) {
            a.setStatus(AppointmentStatus.BOOKED);
            appointments.save(a);
            notifier.booked(a);
            return;
        }
        if (a.getStatus() == AppointmentStatus.CANCELLED && "PAYMENT_NOT_COMPLETED".equals(a.getCancelReason())
                && a.getStartAt().isAfter(Instant.now())) {
            // Late payment: try to take the slot back; if someone else has it, refund in full.
            a.setStatus(AppointmentStatus.BOOKED);
            a.setSlotKey(AppointmentService.slotKey(a.getDoctorId(), a.getStartAt()));
            a.setCancelReason(null);
            a.setCancelledAt(null);
            try {
                appointments.save(a);
                notifier.booked(a);
                return;
            } catch (DuplicateKeyException e) {
                log.info("Late payment {} for a slot that's taken; refunding", p.getId());
            }
        }
        autoRefund(p, "SLOT_NO_LONGER_AVAILABLE");
    }

    @Override public void onFailed(PaymentTransaction p) { release(p); }
    @Override public void onExpired(PaymentTransaction p) { release(p); }

    private void release(PaymentTransaction p) {
        Appointment a = appointments.findById(p.getReferenceId()).orElse(null);
        if (a == null || a.getStatus() != AppointmentStatus.PENDING_PAYMENT) return;
        a.setStatus(AppointmentStatus.CANCELLED);
        a.setSlotKey(null);
        a.setCancelledAt(Instant.now());
        a.setCancelReason("PAYMENT_NOT_COMPLETED");
        appointments.save(a);
        var l = loyalty == null ? null : loyalty.getIfAvailable();
        if (l != null) l.reverseForCancelledAppointment(a, null); // give back points used for the unpaid booking
        String patientUser = patients.findById(a.getPatientId()).map(x -> x.getPlatformUserId()).orElse(null);
        notifications.notify(patientUser, NotificationType.APPOINTMENT_PAYMENT_EXPIRED, null, null,
                AppointmentNotifier.params(a, "en"), "/me");
        audit.recordScoped(null, a.getOrganizationId(), a.getClinicId(), "APPOINTMENT_RELEASED_UNPAID", "Appointment", a.getId(),
                AuditOutcome.SUCCESS, Map.of("paymentId", p.getId()));
    }

    /**
     * Refund policy on cancellation: cancelled by the clinic → full refund; cancelled by the patient at
     * least refundCutoffHours before the start → full refund; later than that → no automatic refund
     * (staff can still refund manually from Payments).
     */
    void onAppointmentCancelled(Appointment a, String actorUserId) {
        var p = payments.getObject().latestFor(PaymentPurpose.APPOINTMENT_PREPAYMENT, a.getId()).orElse(null);
        if (p == null || p.getStatus() != PaymentStatus.PAID) return;
        boolean byPatient = actorUserId != null && actorUserId.equals(p.getPayerUserId());
        if (byPatient) {
            int cutoff = schedules.find(a.getClinicId(), a.getDoctorId()).map(s -> s.getRefundCutoffHours()).orElse(24);
            if (Duration.between(Instant.now(), a.getStartAt()).toHours() < cutoff) return;
        }
        autoRefund(p, byPatient ? "PATIENT_CANCELLED_IN_TIME" : "CLINIC_CANCELLED");
    }

    private void autoRefund(PaymentTransaction p, String reason) {
        try {
            payments.getObject().refund(null, p, null, reason);
        } catch (RuntimeException e) {
            log.error("Automatic refund failed for payment {} — needs manual follow-up", p.getId(), e);
            audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "PAYMENT_AUTO_REFUND_FAILED", "PaymentTransaction",
                    p.getId(), AuditOutcome.FAILURE, Map.of("reason", reason));
        }
    }
}
