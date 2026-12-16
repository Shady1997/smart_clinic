package com.smartclinic.followup;

import com.smartclinic.ai.service.AiRouter;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.clinical.service.VisitService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.country.CountryRegistry;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.consent.ConsentService;
import com.smartclinic.patients.consent.ConsentType;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.realtime.RealtimePublisher;
import com.smartclinic.specialty.SpecialtyTemplate;
import com.smartclinic.specialty.TemplateValidator;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** Epic 13 follow-up chatbot: structured check-ins, instruction-only answers, red-flag escalation to the doctor. */
@Service
public class FollowUpService {
    public record StartInput(String instructions, List<Integer> checkInDays, List<String> questionKeys) {}
    public record View(FollowUpPlan plan, List<FollowUpMessage> messages, List<FollowUpEscalation> escalations, SpecialtyTemplate form) {}
    public record QuestionInfo(String key, SpecialtyTemplate.Field field, String redFlag) {}

    static final int MAX_CHECKINS = 10;
    private static final Set<FollowUpEscalation.Status> OPEN = EnumSet.of(FollowUpEscalation.Status.OPEN, FollowUpEscalation.Status.ACKNOWLEDGED);

    private final FollowUpPlanRepository plans;
    private final FollowUpMessageRepository messages;
    private final FollowUpEscalationRepository escalations;
    private final FollowUpAnswerer answerer;
    private final VisitService visits;
    private final ClinicalAccess access;
    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final OrganizationRepository orgs;
    private final ConsentService consents;
    private final CountryRegistry countries;
    private final JobQueue jobs;
    private final NotificationService notifications;
    private final RealtimePublisher realtime;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private com.smartclinic.billing.Entitlements entitlements;

    public FollowUpService(FollowUpPlanRepository plans, FollowUpMessageRepository messages, FollowUpEscalationRepository escalations,
                           FollowUpAnswerer answerer, VisitService visits, ClinicalAccess access, PatientRepository patients,
                           PatientClinicLinkRepository links, ClinicRepository clinics, OrganizationRepository orgs, ConsentService consents,
                           CountryRegistry countries, JobQueue jobs, NotificationService notifications, RealtimePublisher realtime, AuditService audit) {
        this.plans = plans;
        this.messages = messages;
        this.escalations = escalations;
        this.answerer = answerer;
        this.visits = visits;
        this.access = access;
        this.patients = patients;
        this.links = links;
        this.clinics = clinics;
        this.orgs = orgs;
        this.consents = consents;
        this.countries = countries;
        this.jobs = jobs;
        this.notifications = notifications;
        this.realtime = realtime;
        this.audit = audit;
    }

    public List<QuestionInfo> library() {
        return QuestionLibrary.all().stream().map(q -> new QuestionInfo(q.field().getKey(), q.field(), q.redFlagText())).toList();
    }

    // ===================== start =====================

    public FollowUpPlan start(TenantContext ctx, String visitId, StartInput in) {
        entitlements.requireFeature(ctx.organizationId(), com.smartclinic.billing.PlanCatalog.Feature.FOLLOWUP);
        var visit = visits.get(ctx, visitId);
        var patient = patients.findById(visit.getPatientId()).orElseThrow();
        if (patient.getPlatformUserId() == null) {
            throw new BusinessException(ErrorCode.FOLLOWUP_NO_PORTAL_ACCOUNT,
                    "This patient doesn't have a Smart Clinic account yet. Ask them to create one and connect with their share code.");
        }
        if (!consents.hasActive(patient.getId(), ctx.clinicId(), ConsentType.COMMUNICATIONS)) {
            throw new BusinessException(ErrorCode.FOLLOWUP_CONSENT_REQUIRED,
                    "The patient hasn't agreed to receive follow-up messages. Record their communications consent first.");
        }
        if (!plans.findByClinicIdAndVisitIdAndStatus(ctx.clinicId(), visitId, FollowUpPlan.Status.ACTIVE).isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This visit already has an active follow-up.");
        }
        String instructions = in.instructions() == null ? "" : in.instructions().strip();
        if (instructions.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Write the instructions the patient should follow.");
        if (instructions.length() > 5000) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Instructions can be up to 5000 characters.");
        List<Integer> days = in.checkInDays() == null ? List.of(1, 3, 7) : in.checkInDays().stream().filter(Objects::nonNull).distinct().sorted().toList();
        if (days.isEmpty() || days.size() > MAX_CHECKINS || days.get(0) < 1 || days.get(days.size() - 1) > 90) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose 1–10 check-in days between day 1 and day 90.");
        }
        List<String> keys = in.questionKeys() == null || in.questionKeys().isEmpty() ? QuestionLibrary.DEFAULT : in.questionKeys();
        for (String k : keys) {
            if (QuestionLibrary.get(k).isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Unknown question: " + k);
        }

        var clinic = clinics.findById(ctx.clinicId()).orElseThrow();
        var link = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patient.getId(), "ACTIVE").orElseThrow();
        Instant now = Instant.now();
        var p = new FollowUpPlan();
        p.setOrganizationId(ctx.organizationId());
        p.setClinicId(ctx.clinicId());
        p.setClinicName(clinic.getName());
        p.setPatientId(patient.getId());
        p.setPatientUserId(patient.getPlatformUserId());
        p.setPatientName(link.getDemographics().getFullName());
        p.setVisitId(visitId);
        p.setDoctorId(ctx.userId());
        p.setDoctorName(access.displayName(ctx.userId()));
        p.setInstructions(instructions);
        p.setInstructionItems(FollowUpAnswerer.split(instructions));
        p.setQuestionKeys(new ArrayList<>(new LinkedHashSet<>(keys)));
        p.setEmergencyNumber(countries.require(clinic.getCountryCode()).emergencyNumber());
        p.setLanguage(orgs.findById(ctx.organizationId()).map(o -> o.getDefaultLanguage()).orElse("ar"));
        p.setStartedAt(now);
        p.setLastActivityAt(now);
        int n = 0;
        for (int d : days) {
            var c = new FollowUpPlan.CheckIn();
            c.setId(UUID.randomUUID().toString());
            c.setNumber(++n);
            c.setDueAt(now.plus(Duration.ofDays(d)));
            p.getCheckIns().add(c);
        }
        p.setEndsAt(p.getCheckIns().get(p.getCheckIns().size() - 1).getDueAt().plus(Duration.ofDays(2)));
        p = plans.save(p);

        for (var c : p.getCheckIns()) {
            Map<String, String> payload = Map.of("planId", p.getId(), "checkInId", c.getId());
            jobs.enqueueAt(FollowUpJobs.CHECKIN_DUE, p.getOrganizationId(), p.getClinicId(), payload, c.getDueAt());
            jobs.enqueueAt(FollowUpJobs.CHECKIN_MISSED, p.getOrganizationId(), p.getClinicId(), payload, c.getDueAt().plus(Duration.ofHours(24)));
        }
        jobs.enqueueAt(FollowUpJobs.END, p.getOrganizationId(), p.getClinicId(), Map.of("planId", p.getId()), p.getEndsAt());
        system(p, "FOLLOWUP_STARTED", Map.of("doctor", p.getDoctorName()));
        notifications.notify(p.getPatientUserId(), NotificationType.FOLLOWUP_STARTED, null, null,
                Map.of("doctor", p.getDoctorName(), "clinic", Objects.toString(p.getClinicName(), "")), "/me/follow-ups/" + p.getId());
        audit.record("FOLLOWUP_STARTED", "FollowUpPlan", p.getId(), AuditOutcome.SUCCESS,
                Map.of("visitId", visitId, "checkIns", days.size(), "questions", p.getQuestionKeys().size()));
        return p;
    }

    // ===================== patient side =====================

    public View submitCheckIn(String userId, String planId, String checkInId, Map<String, Object> answers, String note) {
        var p = patientPlan(userId, planId);
        requireActive(p);
        var c = p.getCheckIns().stream().filter(x -> x.getId().equals(checkInId)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.FOLLOWUP_NOT_FOUND, "Check-in not found."));
        if (c.getStatus() == FollowUpPlan.CheckIn.Status.ANSWERED) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "You already answered this check-in.");
        List<String> errors = new ArrayList<>();
        var cleaned = TemplateValidator.clean(QuestionLibrary.form(p.getQuestionKeys()), answers, true, errors);
        if (!errors.isEmpty()) throw new BusinessException(ErrorCode.SPECIALTY_VALUES_INVALID, "Please check your answers.", Map.of("fields", errors));
        String freeText = (note == null ? "" : note.strip());
        if (freeText.length() > 2000) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Your note can be up to 2000 characters.");

        LinkedHashSet<String> flags = new LinkedHashSet<>(QuestionLibrary.redFlags(cleaned));
        cleaned.values().stream().filter(v -> v instanceof String).forEach(v -> flags.addAll(RedFlagDetector.detect((String) v)));
        flags.addAll(RedFlagDetector.detect(freeText));

        c.setAnswers(cleaned);
        c.setAnsweredAt(Instant.now());
        c.setStatus(FollowUpPlan.CheckIn.Status.ANSWERED);
        c.setRedFlags(new ArrayList<>(flags));
        p.setLastActivityAt(Instant.now());
        p.setUnreadForDoctor(p.getUnreadForDoctor() + 1);
        p = plans.save(p);

        var m = message(p, FollowUpMessage.Sender.PATIENT, FollowUpMessage.Kind.CHECK_IN, freeText.isEmpty() ? null : freeText, null, null);
        m.setCheckInId(c.getId());
        m.setParams(Map.of("number", String.valueOf(c.getNumber())));
        messages.save(m);

        if (!flags.isEmpty()) {
            emergency(p, new ArrayList<>(flags), m.getId(), c.getId(), "Check-in " + c.getNumber());
        } else if (QuestionLibrary.worsening(cleaned)) {
            system(p, "FOLLOWUP_WORSE_FORWARDED", Map.of("doctor", p.getDoctorName()));
            escalate(p, FollowUpEscalation.Level.ROUTINE, FollowUpEscalation.Reason.WORSENING, List.of(), "Patient feels worse (check-in " + c.getNumber() + ")",
                    m.getId(), c.getId());
        } else {
            system(p, "FOLLOWUP_THANKS", Map.of());
        }
        audit.recordScoped(userId, p.getOrganizationId(), p.getClinicId(), "FOLLOWUP_CHECKIN_ANSWERED", "FollowUpPlan", p.getId(),
                AuditOutcome.SUCCESS, Map.of("checkIn", c.getNumber(), "redFlags", flags.size()));
        push(p);
        return patientView(userId, planId);
    }

    public View ask(String userId, String planId, String question) {
        var p = patientPlan(userId, planId);
        requireActive(p);
        String q = question == null ? "" : question.strip();
        if (q.isEmpty() || q.length() > 1000) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Write a question (up to 1000 characters).");
        var m = messages.save(message(p, FollowUpMessage.Sender.PATIENT, FollowUpMessage.Kind.QUESTION, q, null, null));
        p.setLastActivityAt(Instant.now());

        var flags = RedFlagDetector.detect(q);
        if (!flags.isEmpty()) {
            p.setUnreadForDoctor(p.getUnreadForDoctor() + 1);
            plans.save(p);
            emergency(p, flags, m.getId(), null, "Question");
            push(p);
            return patientView(userId, planId);
        }
        var settings = orgs.findById(p.getOrganizationId()).map(o -> o.getSettings()).orElseThrow();
        var inputs = new AiRouter.Inputs(settings.isAiEnabled(), settings.isAllowExternalAi(),
                consents.hasActive(p.getPatientId(), p.getClinicId(), ConsentType.AI_PROCESSING),
                consents.hasActive(p.getPatientId(), p.getClinicId(), ConsentType.EXTERNAL_AI_PROCESSING));
        java.util.Optional<FollowUpAnswerer.Answer> answer = java.util.Optional.empty();
        try {
            if (inputs.orgAiEnabled() && inputs.aiConsent()) {
                entitlements.consumeAi(p.getOrganizationId());
                answer = answerer.answer(p, q, inputs);
            }
        } catch (BusinessException quotaOrPlan) {
            // No AI under the plan or quota used up → the doctor answers.
        }
        if (answer.isPresent() && answer.get().covered()) {
            var a = message(p, FollowUpMessage.Sender.BOT, FollowUpMessage.Kind.BOT_ANSWER, answer.get().text(), null, null);
            a.setCitations(answer.get().citations());
            a.setAiRouting(answer.get().routing());
            messages.save(a);
            plans.save(p);
            audit.recordScoped(userId, p.getOrganizationId(), p.getClinicId(), "FOLLOWUP_BOT_ANSWERED", "FollowUpPlan", p.getId(),
                    AuditOutcome.SUCCESS, Map.of("routing", answer.get().routing(), "citations", answer.get().citations()));
        } else {
            p.setUnreadForDoctor(p.getUnreadForDoctor() + 1);
            plans.save(p);
            system(p, "FOLLOWUP_FORWARDED", Map.of("doctor", p.getDoctorName()));
            escalate(p, FollowUpEscalation.Level.ROUTINE, FollowUpEscalation.Reason.QUESTION, List.of(), q, m.getId(), null);
        }
        push(p);
        return patientView(userId, planId);
    }

    public List<FollowUpPlan> patientPlans(String userId) {
        return plans.findByPatientUserIdOrderByStartedAtDesc(userId);
    }

    public View patientView(String userId, String planId) {
        var p = patientPlan(userId, planId);
        // Patients see the conversation; escalation internals stay with the care team.
        return new View(p, messages.findByPlanIdOrderByCreatedAtAsc(planId), List.of(), QuestionLibrary.form(p.getQuestionKeys()));
    }

    public void patientRead(String userId, String planId) {
        var p = patientPlan(userId, planId);
        p.setUnreadForPatient(0);
        plans.save(p);
    }

    // ===================== care team side =====================

    public List<FollowUpPlan> clinicPlans(TenantContext ctx, boolean includeFinished) {
        var statuses = includeFinished ? EnumSet.allOf(FollowUpPlan.Status.class) : EnumSet.of(FollowUpPlan.Status.ACTIVE);
        return plans.findByClinicIdAndStatusInOrderByLastActivityAtDesc(ctx.clinicId(), statuses).stream()
                .sorted(Comparator.comparing((FollowUpPlan x) -> x.getOpenEscalations() == 0)
                        .thenComparing(FollowUpPlan::getLastActivityAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    public List<FollowUpPlan> forPatient(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        return plans.findByClinicIdAndPatientIdOrderByStartedAtDesc(ctx.clinicId(), patientId);
    }

    public View doctorView(TenantContext ctx, String planId) {
        var p = clinicPlan(ctx, planId);
        audit.record("FOLLOWUP_VIEWED", "FollowUpPlan", planId, AuditOutcome.SUCCESS, Map.of());
        return new View(p, messages.findByPlanIdOrderByCreatedAtAsc(planId), escalations.findByPlanIdOrderByCreatedAtDesc(planId),
                QuestionLibrary.form(p.getQuestionKeys()));
    }

    public void doctorRead(TenantContext ctx, String planId) {
        var p = clinicPlan(ctx, planId);
        p.setUnreadForDoctor(0);
        plans.save(p);
    }

    public View reply(TenantContext ctx, String planId, String text) {
        var p = clinicPlan(ctx, planId);
        String t = text == null ? "" : text.strip();
        if (t.isEmpty() || t.length() > 4000) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Write a message (up to 4000 characters).");
        var m = message(p, FollowUpMessage.Sender.DOCTOR, FollowUpMessage.Kind.DOCTOR_REPLY, t, null, null);
        m.setParams(Map.of("name", access.displayName(ctx.userId())));
        messages.save(m);
        p.setUnreadForPatient(p.getUnreadForPatient() + 1);
        p.setLastActivityAt(Instant.now());
        plans.save(p);
        notifications.notify(p.getPatientUserId(), NotificationType.FOLLOWUP_REPLY, null, null,
                Map.of("doctor", access.displayName(ctx.userId())), "/me/follow-ups/" + p.getId());
        audit.record("FOLLOWUP_REPLIED", "FollowUpPlan", planId, AuditOutcome.SUCCESS, Map.of());
        push(p);
        return doctorView(ctx, planId);
    }

    public View updateEscalation(TenantContext ctx, String planId, String escalationId, boolean resolve, String note) {
        var p = clinicPlan(ctx, planId);
        var e = escalations.findByIdAndPlanId(escalationId, planId)
                .orElseThrow(() -> new BusinessException(ErrorCode.FOLLOWUP_NOT_FOUND, "Escalation not found."));
        if (e.getStatus() == FollowUpEscalation.Status.RESOLVED) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Already resolved.");
        Instant now = Instant.now();
        if (e.getAcknowledgedAt() == null) {
            e.setAcknowledgedAt(now);
            e.setAcknowledgedBy(ctx.userId());
        }
        e.setStatus(resolve ? FollowUpEscalation.Status.RESOLVED : FollowUpEscalation.Status.ACKNOWLEDGED);
        if (resolve) {
            e.setResolvedAt(now);
            e.setResolvedBy(ctx.userId());
        }
        if (note != null && !note.isBlank()) e.setNote(note.strip());
        escalations.save(e);
        recount(p);
        audit.record(resolve ? "FOLLOWUP_ESCALATION_RESOLVED" : "FOLLOWUP_ESCALATION_ACKNOWLEDGED", "FollowUpEscalation", e.getId(),
                AuditOutcome.SUCCESS, Map.of("planId", planId, "level", e.getLevel().name()));
        return doctorView(ctx, planId);
    }

    public View end(TenantContext ctx, String planId) {
        var p = clinicPlan(ctx, planId);
        requireActive(p);
        p.setStatus(FollowUpPlan.Status.ENDED);
        p.setEndedAt(Instant.now());
        p.setEndedBy(ctx.userId());
        p.setOutcomeSummary(outcome(p));
        plans.save(p);
        system(p, "FOLLOWUP_ENDED", Map.of("doctor", access.displayName(ctx.userId())));
        audit.record("FOLLOWUP_ENDED", "FollowUpPlan", planId, AuditOutcome.SUCCESS, Map.of());
        push(p);
        return doctorView(ctx, planId);
    }

    // ===================== scheduled =====================

    void checkInDue(String planId, String checkInId) {
        var p = plans.findById(planId).orElse(null);
        if (p == null || p.getStatus() != FollowUpPlan.Status.ACTIVE) return;
        var c = p.getCheckIns().stream().filter(x -> x.getId().equals(checkInId)).findFirst().orElse(null);
        if (c == null || c.getStatus() != FollowUpPlan.CheckIn.Status.SCHEDULED) return;
        c.setStatus(FollowUpPlan.CheckIn.Status.DUE);
        p.setUnreadForPatient(p.getUnreadForPatient() + 1);
        plans.save(p);
        system(p, "FOLLOWUP_CHECKIN_DUE", Map.of("number", String.valueOf(c.getNumber())));
        notifications.notify(p.getPatientUserId(), NotificationType.FOLLOWUP_CHECKIN_DUE, null, null,
                Map.of("doctor", p.getDoctorName()), "/me/follow-ups/" + p.getId());
        if (whatsappCheckIns != null) whatsappCheckIns.ifAvailable(w -> w.send(p, c));
        push(p);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<FollowUpWhatsApp> whatsappCheckIns;

    /**
     * A quick answer from WhatsApp buttons: BETTER, SAME or WORSE. WORSE goes to the doctor straight away; the full
     * check-in in the app stays possible for details.
     */
    public void quickCheckIn(String planId, String checkInId, String feeling) {
        var p = plans.findById(planId).orElse(null);
        if (p == null || p.getStatus() != FollowUpPlan.Status.ACTIVE) return;
        var c = p.getCheckIns().stream().filter(x -> x.getId().equals(checkInId)).findFirst().orElse(null);
        if (c == null || c.getStatus() == FollowUpPlan.CheckIn.Status.ANSWERED) return;
        String f = feeling == null ? "" : feeling.toUpperCase(java.util.Locale.ROOT);
        if (!List.of("BETTER", "SAME", "WORSE").contains(f)) return;
        c.setAnswers(new java.util.LinkedHashMap<>(Map.of("feeling", f.toLowerCase(java.util.Locale.ROOT), "via", "whatsapp")));
        c.setAnsweredAt(Instant.now());
        c.setStatus(FollowUpPlan.CheckIn.Status.ANSWERED);
        p.setLastActivityAt(Instant.now());
        p.setUnreadForDoctor(p.getUnreadForDoctor() + 1);
        p = plans.save(p);
        var m = message(p, FollowUpMessage.Sender.PATIENT, FollowUpMessage.Kind.CHECK_IN, null, null, null);
        m.setCheckInId(c.getId());
        m.setParams(Map.of("number", String.valueOf(c.getNumber()), "feeling", f.toLowerCase(java.util.Locale.ROOT), "via", "whatsapp"));
        messages.save(m);
        if ("WORSE".equals(f)) {
            system(p, "FOLLOWUP_WORSE_FORWARDED", Map.of("doctor", p.getDoctorName()));
            escalate(p, FollowUpEscalation.Level.ROUTINE, FollowUpEscalation.Reason.WORSENING, List.of(),
                    "Patient feels worse (WhatsApp, check-in " + c.getNumber() + ")", m.getId(), c.getId());
        } else {
            system(p, "FOLLOWUP_THANKS", Map.of());
        }
        audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "FOLLOWUP_CHECKIN_ANSWERED", "FollowUpPlan", p.getId(),
                AuditOutcome.SUCCESS, Map.of("checkIn", c.getNumber(), "via", "whatsapp", "feeling", f));
        push(p);
    }

    void checkInMissed(String planId, String checkInId) {
        var p = plans.findById(planId).orElse(null);
        if (p == null || p.getStatus() != FollowUpPlan.Status.ACTIVE) return;
        var c = p.getCheckIns().stream().filter(x -> x.getId().equals(checkInId)).findFirst().orElse(null);
        if (c == null || c.getStatus() != FollowUpPlan.CheckIn.Status.DUE) return;
        c.setStatus(FollowUpPlan.CheckIn.Status.MISSED);
        plans.save(p);
        var done = p.getCheckIns().stream().filter(x -> x.getNumber() <= c.getNumber()).toList();
        boolean twoMissed = done.size() >= 2 && done.subList(done.size() - 2, done.size()).stream()
                .allMatch(x -> x.getStatus() == FollowUpPlan.CheckIn.Status.MISSED);
        boolean alreadyOpen = escalations.findByPlanIdOrderByCreatedAtDesc(planId).stream()
                .anyMatch(e -> e.getReason() == FollowUpEscalation.Reason.MISSED_CHECK_INS && OPEN.contains(e.getStatus()));
        if (twoMissed && !alreadyOpen) {
            escalate(p, FollowUpEscalation.Level.ROUTINE, FollowUpEscalation.Reason.MISSED_CHECK_INS, List.of(),
                    "Two check-ins in a row were not answered.", null, c.getId());
        }
    }

    void complete(String planId) {
        var p = plans.findById(planId).orElse(null);
        if (p == null || p.getStatus() != FollowUpPlan.Status.ACTIVE || p.getEndsAt().isAfter(Instant.now().plusSeconds(5))) return;
        p.setStatus(FollowUpPlan.Status.COMPLETED);
        p.setEndedAt(Instant.now());
        p.setOutcomeSummary(outcome(p));
        plans.save(p);
        system(p, "FOLLOWUP_COMPLETED", Map.of());
        push(p);
    }

    // ===================== helpers =====================

    private void emergency(FollowUpPlan p, List<String> signs, String messageId, String checkInId, String where) {
        var m = message(p, FollowUpMessage.Sender.SYSTEM, FollowUpMessage.Kind.EMERGENCY, null, "FOLLOWUP_EMERGENCY",
                Map.of("number", Objects.toString(p.getEmergencyNumber(), "")));
        messages.save(m);
        escalate(p, FollowUpEscalation.Level.URGENT, FollowUpEscalation.Reason.RED_FLAG, signs, where + ": " + String.join(", ", signs), messageId, checkInId);
    }

    private void escalate(FollowUpPlan p, FollowUpEscalation.Level level, FollowUpEscalation.Reason reason, List<String> signs, String detail,
                          String messageId, String checkInId) {
        var e = new FollowUpEscalation();
        e.setPlanId(p.getId());
        e.setOrganizationId(p.getOrganizationId());
        e.setClinicId(p.getClinicId());
        e.setPatientId(p.getPatientId());
        e.setPatientName(p.getPatientName());
        e.setDoctorId(p.getDoctorId());
        e.setLevel(level);
        e.setReason(reason);
        e.setSigns(signs);
        e.setDetail(detail != null && detail.length() > 500 ? detail.substring(0, 500) + "…" : detail);
        e.setMessageId(messageId);
        e.setCheckInId(checkInId);
        e.setCreatedAt(Instant.now());
        escalations.insert(e);
        recount(p);
        notifications.notify(p.getDoctorId(), NotificationType.FOLLOWUP_ESCALATION, p.getOrganizationId(), p.getClinicId(),
                Map.of("patient", Objects.toString(p.getPatientName(), ""), "level", level.name(), "reason", reason.name()),
                "/follow-ups?plan=" + p.getId());
        audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "FOLLOWUP_ESCALATED", "FollowUpPlan", p.getId(),
                AuditOutcome.SUCCESS, Map.of("level", level.name(), "reason", reason.name()));
    }

    private void recount(FollowUpPlan p) {
        int open = (int) escalations.findByPlanIdOrderByCreatedAtDesc(p.getId()).stream().filter(e -> OPEN.contains(e.getStatus())).count();
        var fresh = plans.findById(p.getId()).orElse(p);
        fresh.setOpenEscalations(open);
        plans.save(fresh);
        p.setOpenEscalations(open);
    }

    private FollowUpMessage message(FollowUpPlan p, FollowUpMessage.Sender sender, FollowUpMessage.Kind kind, String text, String key,
                                    Map<String, String> params) {
        var m = new FollowUpMessage();
        m.setPlanId(p.getId());
        m.setClinicId(p.getClinicId());
        m.setSender(sender);
        m.setKind(kind);
        m.setText(text);
        m.setKey(key);
        m.setParams(params);
        m.setCreatedAt(Instant.now());
        return m;
    }

    private void system(FollowUpPlan p, String key, Map<String, String> params) {
        messages.save(message(p, FollowUpMessage.Sender.SYSTEM, FollowUpMessage.Kind.SYSTEM, null, key, params));
    }

    private void push(FollowUpPlan p) {
        Map<String, Object> payload = Map.of("event", "FOLLOWUP", "planId", p.getId());
        realtime.toUser(p.getPatientUserId(), "followup", payload);
        realtime.toUser(p.getDoctorId(), "followup", payload);
    }

    /** Deterministic outcome for the doctor: answers trend, red flags, escalations. */
    String outcome(FollowUpPlan p) {
        var answered = p.getCheckIns().stream().filter(c -> c.getStatus() == FollowUpPlan.CheckIn.Status.ANSWERED).toList();
        String trend = String.join(" → ", answered.stream().map(c -> Objects.toString(c.getAnswers().get("overall"), "?")).toList());
        long flags = answered.stream().mapToLong(c -> c.getRedFlags().size()).sum();
        var esc = escalations.findByPlanIdOrderByCreatedAtDesc(p.getId());
        return "Check-ins answered: " + answered.size() + "/" + p.getCheckIns().size()
                + (trend.isEmpty() ? "" : ". Overall: " + trend)
                + ". Red flags: " + flags + ". Escalations: " + esc.size()
                + " (" + esc.stream().filter(e -> e.getStatus() == FollowUpEscalation.Status.RESOLVED).count() + " resolved).";
    }

    private void requireActive(FollowUpPlan p) {
        if (p.getStatus() != FollowUpPlan.Status.ACTIVE) throw new BusinessException(ErrorCode.FOLLOWUP_NOT_ACTIVE, "This follow-up has ended.");
    }

    private FollowUpPlan patientPlan(String userId, String planId) {
        return plans.findByIdAndPatientUserId(planId, userId).orElseThrow(FollowUpService::notFound);
    }

    private FollowUpPlan clinicPlan(TenantContext ctx, String planId) {
        var p = plans.findByIdAndClinicId(planId, ctx.clinicId()).orElseThrow(FollowUpService::notFound);
        access.requirePatient(ctx, p.getPatientId());
        return p;
    }

    private static BusinessException notFound() { return new BusinessException(ErrorCode.FOLLOWUP_NOT_FOUND, "Follow-up not found."); }
}
