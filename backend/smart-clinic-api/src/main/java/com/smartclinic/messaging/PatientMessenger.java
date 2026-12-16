package com.smartclinic.messaging;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.notifications.email.EmailService;
import com.smartclinic.notifications.whatsapp.PhoneNumbers;
import com.smartclinic.notifications.whatsapp.WhatsAppProperties;
import com.smartclinic.notifications.whatsapp.WhatsAppSender;
import com.smartclinic.patients.consent.ConsentService;
import com.smartclinic.patients.consent.ConsentType;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Messages from the clinic to a patient (automations, surveys). The rules from the plan:
 * - only to patients who agreed to messages from this clinic (COMMUNICATIONS consent) — in-app messages to the
 *   patient's own account are the exception, they stay inside the app;
 * - the text is the clinic's own wording with a few placeholders, never clinical data (no diagnosis, results or
 *   medicines are ever filled in);
 * - each channel is sent by a background job, so a slow gateway never blocks the clinic.
 */
@Service
public class PatientMessenger implements JobHandler {
    public static final String TYPE = "PATIENT_MESSAGE";
    public enum Channel { IN_APP, EMAIL, SMS, WHATSAPP }
    public record Result(List<Channel> queued, List<String> skipped) {}

    private final PatientClinicLinkRepository links;
    private final PatientRepository patients;
    private final ClinicRepository clinics;
    private final ConsentService consents;
    private final NotificationService notifications;
    private final EmailService email;
    private final SmsSender sms;
    private final WhatsAppSender whatsapp;
    private final WhatsAppProperties waProps;
    private final JobQueue jobs;
    private final com.smartclinic.identity.repo.PlatformUserRepository users;

    public PatientMessenger(PatientClinicLinkRepository links, PatientRepository patients, ClinicRepository clinics, ConsentService consents,
                            NotificationService notifications, EmailService email, SmsSender sms, WhatsAppSender whatsapp,
                            WhatsAppProperties waProps, JobQueue jobs, com.smartclinic.identity.repo.PlatformUserRepository users) {
        this.links = links;
        this.patients = patients;
        this.clinics = clinics;
        this.consents = consents;
        this.notifications = notifications;
        this.email = email;
        this.sms = sms;
        this.whatsapp = whatsapp;
        this.waProps = waProps;
        this.jobs = jobs;
        this.users = users;
    }

    /** Queues the message on each channel the patient can and may receive. Placeholders: {firstName} {clinic} {doctor} {date} {time} {link}. */
    public Result send(String organizationId, String clinicId, String patientId, Set<Channel> channels, String template, Map<String, String> values) {
        var link = links.findByClinicIdAndPatientIdAndStatus(clinicId, patientId, "ACTIVE").orElse(null);
        if (link == null) return new Result(List.of(), List.of("NOT_A_PATIENT"));
        var clinic = clinics.findById(clinicId).orElse(null);
        Map<String, String> v = new HashMap<>(values == null ? Map.of() : values);
        String full = link.getDemographics() == null ? "" : Objects.toString(link.getDemographics().getFullName(), "");
        v.putIfAbsent("firstName", full.isBlank() ? "" : full.strip().split("\\s+")[0]);
        v.putIfAbsent("clinic", clinic == null ? "" : clinic.getName());
        String text = fill(template, v);
        boolean consent = consents.hasActive(patientId, clinicId, ConsentType.COMMUNICATIONS);
        String userId = patients.findById(patientId).map(p -> p.getPlatformUserId()).orElse(null);
        List<Channel> queued = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (Channel ch : channels) {
            String reason = blocked(ch, link, userId, consent, clinic != null && Boolean.TRUE.equals(clinic.getWhatsappReminders()));
            if (reason != null) { skipped.add(ch + ":" + reason); continue; }
            jobs.enqueue(TYPE, organizationId, clinicId, Map.of("channel", ch.name(), "patientId", patientId, "text", text,
                    "clinicName", Objects.toString(v.get("clinic"), "")));
            queued.add(ch);
        }
        return new Result(queued, skipped);
    }

    String blocked(Channel ch, PatientClinicLink link, String userId, boolean consent, boolean clinicWhatsapp) {
        var d = link.getDemographics();
        return switch (ch) {
            case IN_APP -> userId == null ? "NO_APP_ACCOUNT" : null;
            case EMAIL -> !consent ? "NO_CONSENT" : d == null || d.getEmail() == null || d.getEmail().isBlank() ? "NO_EMAIL" : null;
            case SMS -> !consent ? "NO_CONSENT" : !sms.enabled() ? "SMS_OFF" : d == null || d.getPhone() == null ? "NO_PHONE" : null;
            case WHATSAPP -> !consent ? "NO_CONSENT" : waProps == null || !waProps.enabled() || !clinicWhatsapp ? "WHATSAPP_OFF"
                    : d == null || d.getPhone() == null || !Boolean.TRUE.equals(d.getWhatsappOptIn()) ? "NO_WHATSAPP_OPT_IN" : null;
        };
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) throws Exception {
        var p = job.getPayload();
        Channel ch = Channel.valueOf(p.get("channel"));
        var link = links.findByClinicIdAndPatientIdAndStatus(job.getClinicId(), p.get("patientId"), "ACTIVE").orElse(null);
        if (link == null) return;
        var d = link.getDemographics();
        String country = clinics.findById(job.getClinicId()).map(c -> c.getCountryCode()).orElse("EG");
        switch (ch) {
            case IN_APP -> patients.findById(p.get("patientId")).map(x -> x.getPlatformUserId()).ifPresent(uid ->
                    notifications.notify(uid, NotificationType.CLINIC_MESSAGE, job.getOrganizationId(), job.getClinicId(),
                            Map.of("clinic", p.get("clinicName"), "text", p.get("text")), "/me"));
            case EMAIL -> email.send(d.getEmail(), "clinic-message", Objects.toString(d.getPreferredLanguage(), "ar"),
                    Map.of("clinic", p.get("clinicName"), "text", p.get("text")));
            case SMS -> {
                var to = PhoneNumbers.international(d.getPhone(), country);
                if (to.isPresent()) sms.send(to.get(), p.get("text"));
            }
            case WHATSAPP -> {
                var to = PhoneNumbers.international(d.getPhone(), country);
                if (to.isPresent()) whatsapp.sendTemplate(to.get(), waProps.messageTemplate(), waProps.language(d.getPreferredLanguage()),
                        List.of(p.get("clinicName"), p.get("text")));
            }
        }
    }

    /** Replaces {name} placeholders; unknown ones are removed. Pure; unit-tested. */
    public static String fill(String template, Map<String, String> values) {
        String out = template == null ? "" : template;
        for (var e : values.entrySet()) out = out.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
        return out.replaceAll("\\{[a-zA-Z]+}", "").replaceAll("[ \\t]{2,}", " ").strip();
    }
}
