package com.smartclinic.notifications.whatsapp;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Booking confirmations and reminders on WhatsApp. Sent only when WhatsApp is set up (.env), the clinic turned
 * it on, and the patient agreed (whatsappOptIn). Messages go through the job queue so a failed send is retried
 * and the request that booked the appointment never waits for WhatsApp.
 */
@Component
public class WhatsAppNotifier implements JobHandler {
    public static final String TYPE = "WHATSAPP_MESSAGE";
    public enum Kind { CONFIRMATION, REMINDER }

    private final WhatsAppProperties props;
    private final WhatsAppSender sender;
    private final JobQueue jobs;
    private final ClinicRepository clinics;
    private final PatientClinicLinkRepository links;
    private final MongoTemplate mongo;

    public WhatsAppNotifier(WhatsAppProperties props, WhatsAppSender sender, JobQueue jobs, ClinicRepository clinics,
                            PatientClinicLinkRepository links, MongoTemplate mongo) {
        this.props = props;
        this.sender = sender;
        this.jobs = jobs;
        this.clinics = clinics;
        this.links = links;
        this.mongo = mongo;
    }

    /** True when a message would be sent for this appointment right now. */
    public boolean eligible(Appointment a) {
        return target(a).isPresent();
    }

    public void enqueue(Appointment a, Kind kind) {
        if (!eligible(a)) return;
        jobs.enqueue(TYPE, a.getOrganizationId(), a.getClinicId(), Map.of("appointmentId", a.getId(), "kind", kind.name(),
                "startEpoch", String.valueOf(a.getStartAt().getEpochSecond())));
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) {
        var p = job.getPayload();
        Appointment a = mongo.findById(p.get("appointmentId"), Appointment.class);
        if (a == null || !a.getClinicId().equals(job.getClinicId())) return;
        boolean stillOn = a.getStatus() == AppointmentStatus.BOOKED || a.getStatus() == AppointmentStatus.CHECKED_IN;
        boolean sameTime = String.valueOf(a.getStartAt().getEpochSecond()).equals(p.get("startEpoch"));
        if (!stillOn || !sameTime || a.getStartAt().isBefore(Instant.now())) return;
        var t = target(a).orElse(null);
        if (t == null) return; // switched off or consent withdrawn since it was queued
        Kind kind = Kind.valueOf(p.get("kind"));
        String template = kind == Kind.REMINDER ? props.reminderTemplate() : props.confirmationTemplate();
        if (template == null || template.isBlank()) return;
        String lang = "en".equals(t.link().getDemographics().getPreferredLanguage()) ? "en" : "ar";
        sender.sendTemplate(t.to(), template, props.language(lang), values(a, t.link(), lang));
    }

    static List<String> values(Appointment a, PatientClinicLink link, String lang) {
        ZoneId zone = ZoneId.of(a.getTimezone());
        Locale locale = "ar".equals(lang) ? Locale.forLanguageTag("ar-EG") : Locale.ENGLISH;
        String when = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, h:mm a", locale).format(a.getStartAt().atZone(zone));
        String name = link.getDemographics() == null ? null : link.getDemographics().getFullName();
        return List.of(name == null ? "" : name, a.getDoctorName() == null ? "" : a.getDoctorName(),
                a.getClinicName() == null ? "" : a.getClinicName(), when);
    }

    private record Target(String to, PatientClinicLink link) {}

    private Optional<Target> target(Appointment a) {
        if (!props.enabled() || a.getPatientId() == null) return Optional.empty();
        Clinic clinic = clinics.findById(a.getClinicId()).orElse(null);
        if (clinic == null || !clinic.whatsappOn()) return Optional.empty();
        var link = links.findByClinicIdAndPatientIdAndStatus(a.getClinicId(), a.getPatientId(), "ACTIVE").orElse(null);
        if (link == null || link.getDemographics() == null || !Boolean.TRUE.equals(link.getDemographics().getWhatsappOptIn())) {
            return Optional.empty();
        }
        return PhoneNumbers.international(link.getDemographics().getPhone(), clinic.getCountryCode()).map(to -> new Target(to, link));
    }
}
