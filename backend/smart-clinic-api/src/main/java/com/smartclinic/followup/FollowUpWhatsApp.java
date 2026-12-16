package com.smartclinic.followup;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.whatsapp.PhoneNumbers;
import com.smartclinic.notifications.whatsapp.WhatsAppProperties;
import com.smartclinic.notifications.whatsapp.WhatsAppSender;
import com.smartclinic.patients.consent.ConsentService;
import com.smartclinic.patients.consent.ConsentType;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Follow-up check-ins on WhatsApp (plan: "day 1, 2, 5" conversations): when a check-in is due, a template with three
 * buttons — Better / Same / Worse — goes to patients who agreed to WhatsApp messages from the clinic. The button
 * press comes back through WhatsAppWebhookController. Never any clinical detail in the message itself.
 */
@Component
public class FollowUpWhatsApp implements JobHandler {
    public static final String TYPE = "FOLLOWUP_WHATSAPP_CHECKIN";
    private final WhatsAppProperties props;
    private final WhatsAppSender sender;
    private final JobQueue jobs;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final ConsentService consents;
    private final FollowUpPlanRepository plans;

    public FollowUpWhatsApp(WhatsAppProperties props, WhatsAppSender sender, JobQueue jobs, PatientClinicLinkRepository links,
                            ClinicRepository clinics, ConsentService consents, FollowUpPlanRepository plans) {
        this.props = props;
        this.sender = sender;
        this.jobs = jobs;
        this.links = links;
        this.clinics = clinics;
        this.consents = consents;
        this.plans = plans;
    }

    void send(FollowUpPlan p, FollowUpPlan.CheckIn c) {
        if (props == null || !props.enabled()) return;
        jobs.enqueue(TYPE, p.getOrganizationId(), p.getClinicId(), Map.of("planId", p.getId(), "checkInId", c.getId()));
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) {
        var p = plans.findById(job.getPayload().get("planId")).orElse(null);
        if (p == null || p.getStatus() != FollowUpPlan.Status.ACTIVE) return;
        var clinic = clinics.findById(p.getClinicId()).orElse(null);
        if (clinic == null || !Boolean.TRUE.equals(clinic.getWhatsappReminders())) return;
        var link = links.findByClinicIdAndPatientIdAndStatus(p.getClinicId(), p.getPatientId(), "ACTIVE").orElse(null);
        if (link == null || link.getDemographics() == null || !Boolean.TRUE.equals(link.getDemographics().getWhatsappOptIn())) return;
        if (!consents.hasActive(p.getPatientId(), p.getClinicId(), ConsentType.COMMUNICATIONS)) return;
        var to = PhoneNumbers.international(link.getDemographics().getPhone(), clinic.getCountryCode());
        if (to.isEmpty()) return;
        String first = Objects.toString(p.getPatientName(), "").strip().split("\\s+")[0];
        String checkIn = job.getPayload().get("checkInId");
        sender.sendTemplateWithButtons(to.get(), props.checkinTemplate(), props.language(Objects.toString(p.getLanguage(), "ar")),
                List.of(first, Objects.toString(p.getDoctorName(), "")),
                List.of(payload(p.getId(), checkIn, "BETTER"), payload(p.getId(), checkIn, "SAME"), payload(p.getId(), checkIn, "WORSE")));
    }

    /** "fu|<planId>|<checkInId>|BETTER" — signed by Meta's webhook signature on the way back. */
    public static String payload(String planId, String checkInId, String feeling) { return "fu|" + planId + "|" + checkInId + "|" + feeling; }
}
