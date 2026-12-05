package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.notifications.whatsapp.WhatsAppNotifier;
import com.smartclinic.patients.repo.PatientRepository;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Turns appointment events into notifications. Patients are notified only if they have a portal
 * account. Doctors get in-app notifications with the patient's name; their emails are generic.
 */
@Component
public class AppointmentNotifier {
    private static final Duration MIN_LEAD_FOR_REMINDER = Duration.ofHours(2);

    private final NotificationService notifications;
    private final PatientRepository patients;
    private final PlatformUserRepository users;
    private final JobQueue jobs;
    private final Duration reminderBefore;
    private org.springframework.beans.factory.ObjectProvider<WhatsAppNotifier> whatsapp;

    @org.springframework.beans.factory.annotation.Autowired
    void setWhatsapp(org.springframework.beans.factory.ObjectProvider<WhatsAppNotifier> whatsapp) { this.whatsapp = whatsapp; }

    public AppointmentNotifier(NotificationService notifications, PatientRepository patients, PlatformUserRepository users,
                               JobQueue jobs, AppProperties props) {
        this.notifications = notifications;
        this.patients = patients;
        this.users = users;
        this.jobs = jobs;
        int hours = props.notifications() == null ? 24 : props.notifications().reminderHoursBefore();
        this.reminderBefore = Duration.ofHours(hours);
    }

    public void booked(Appointment a) {
        notifyPatient(a, NotificationType.APPOINTMENT_CONFIRMED);
        if (a.getSource() == Appointment.Source.PATIENT_PORTAL) notifyDoctor(a, NotificationType.ONLINE_BOOKING_RECEIVED);
        whatsapp(a, WhatsAppNotifier.Kind.CONFIRMATION);
        scheduleReminder(a);
    }

    public void rescheduled(Appointment a) {
        notifyPatient(a, NotificationType.APPOINTMENT_RESCHEDULED);
        scheduleReminder(a); // the earlier reminder job sees a different start time and skips itself
    }

    public void cancelled(Appointment a, String actorUserId) {
        String patientUser = patientUserId(a);
        if (patientUser != null && patientUser.equals(actorUserId)) {
            notifyDoctor(a, NotificationType.ONLINE_BOOKING_CANCELLED);
        } else {
            notifyPatient(a, NotificationType.APPOINTMENT_CANCELLED);
        }
    }

    public void remind(Appointment a) {
        notifyPatient(a, NotificationType.APPOINTMENT_REMINDER);
        whatsapp(a, WhatsAppNotifier.Kind.REMINDER);
    }

    private void whatsapp(Appointment a, WhatsAppNotifier.Kind kind) {
        var w = whatsapp == null ? null : whatsapp.getIfAvailable();
        if (w != null) w.enqueue(a, kind);
    }

    private boolean whatsappEligible(Appointment a) {
        var w = whatsapp == null ? null : whatsapp.getIfAvailable();
        return w != null && w.eligible(a);
    }

    void scheduleReminder(Appointment a) {
        Instant now = Instant.now();
        if ((patientUserId(a) == null && !whatsappEligible(a)) || a.getStartAt().isBefore(now.plus(MIN_LEAD_FOR_REMINDER))) return;
        Instant runAt = a.getStartAt().minus(reminderBefore);
        if (runAt.isBefore(now)) runAt = now;
        jobs.enqueueAt(AppointmentReminderJob.TYPE, a.getOrganizationId(), a.getClinicId(),
                Map.of("appointmentId", a.getId(), "startEpoch", String.valueOf(a.getStartAt().getEpochSecond())), runAt);
    }

    private void notifyPatient(Appointment a, NotificationType type) {
        String userId = patientUserId(a);
        if (userId == null) return;
        String lang = users.findById(userId).map(u -> u.getPreferredLanguage()).orElse("ar");
        notifications.notify(userId, type, null, null, params(a, lang), "/me");
    }

    private void notifyDoctor(Appointment a, NotificationType type) {
        String lang = users.findById(a.getDoctorId()).map(u -> u.getPreferredLanguage()).orElse("ar");
        var p = new java.util.HashMap<>(params(a, lang));
        p.put("patient", a.getPatientName() == null ? "" : a.getPatientName());
        String day = a.getStartAt().atZone(ZoneId.of(a.getTimezone())).toLocalDate().toString();
        notifications.notify(a.getDoctorId(), type, a.getOrganizationId(), a.getClinicId(), p, "/appointments?date=" + day);
    }

    private String patientUserId(Appointment a) {
        return patients.findById(a.getPatientId()).map(p -> p.getPlatformUserId()).orElse(null);
    }

    static Map<String, String> params(Appointment a, String lang) {
        ZoneId zone = ZoneId.of(a.getTimezone());
        Locale locale = "ar".equals(lang) ? Locale.forLanguageTag("ar") : Locale.ENGLISH;
        String when = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", locale).format(a.getStartAt().atZone(zone));
        return Map.of(
                "doctor", a.getDoctorName() == null ? "" : a.getDoctorName(),
                "clinic", a.getClinicName() == null ? "" : a.getClinicName(),
                "startAt", a.getStartAt().toString(),
                "timezone", a.getTimezone(),
                "when", when);
    }
}
