package com.smartclinic.automation;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.messaging.PatientMessenger;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** Rules (create, edit, pause, recommended set), their log, and turning events into scheduled steps. */
@Service
public class AutomationService {
    static final int MAX_STEPS = 6;
    static final int MAX_DELAY_MINUTES = 60 * 24 * 60; // 60 days

    public record RuleInput(String name, AutomationTrigger trigger, Boolean active, Integer days, String doctorId, String tag, List<AutomationRule.Step> steps) {}

    private final MongoTemplate mongo;
    private final JobQueue jobs;
    private final ClinicMembershipRepository members;
    private final AuditService audit;

    public AutomationService(MongoTemplate mongo, JobQueue jobs, ClinicMembershipRepository members, AuditService audit) {
        this.mongo = mongo;
        this.jobs = jobs;
        this.members = members;
        this.audit = audit;
    }

    public List<AutomationRule> rules(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId())).with(Sort.by("name")), AutomationRule.class);
    }

    public List<AutomationRun> runs(TenantContext ctx, String ruleId) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId());
        if (ruleId != null && !ruleId.isBlank()) c = c.and("ruleId").is(ruleId);
        return mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200), AutomationRun.class);
    }

    public AutomationRule save(TenantContext ctx, String id, RuleInput in) {
        AutomationRule r = id == null ? new AutomationRule() : require(ctx, id);
        if (id == null) {
            r.setOrganizationId(ctx.organizationId());
            r.setClinicId(ctx.clinicId());
        }
        apply(ctx, r, in);
        r = mongo.save(r);
        audit.record(id == null ? "AUTOMATION_CREATED" : "AUTOMATION_UPDATED", "AutomationRule", r.getId(), AuditOutcome.SUCCESS,
                Map.of("trigger", r.getTrigger().name(), "active", r.isActive()));
        return r;
    }

    public AutomationRule setActive(TenantContext ctx, String id, boolean active) {
        AutomationRule r = require(ctx, id);
        r.setActive(active);
        r = mongo.save(r);
        audit.record(active ? "AUTOMATION_RESUMED" : "AUTOMATION_PAUSED", "AutomationRule", id, AuditOutcome.SUCCESS, Map.of());
        return r;
    }

    public void delete(TenantContext ctx, String id) {
        AutomationRule r = require(ctx, id);
        mongo.remove(r);
        audit.record("AUTOMATION_DELETED", "AutomationRule", id, AuditOutcome.SUCCESS, Map.of("name", r.getName()));
    }

    /** The recommended set, added paused so the clinic reads and adjusts the wording before switching them on. */
    public List<AutomationRule> addRecommended(TenantContext ctx, boolean arabic) {
        List<AutomationRule> out = new ArrayList<>();
        for (RuleInput in : RecommendedRules.all(arabic)) {
            boolean exists = mongo.exists(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("name").is(in.name())), AutomationRule.class);
            if (!exists) out.add(save(ctx, null, in));
        }
        return out;
    }

    /** An event happened: schedule each step of each matching active rule, once per subject. */
    @EventListener
    public void on(ClinicEvent e) {
        if (e.clinicId() == null || e.trigger() == null) return;
        List<AutomationRule> rules = mongo.find(new Query(Criteria.where("clinicId").is(e.clinicId()).and("trigger").is(e.trigger()).and("active").is(true)), AutomationRule.class);
        if (rules.isEmpty()) return;
        PatientClinicLink link = e.patientId() == null ? null : mongo.findOne(new Query(Criteria.where("clinicId").is(e.clinicId())
                .and("patientId").is(e.patientId()).and("status").is("ACTIVE")), PatientClinicLink.class);
        Map<String, String> values = e.values() == null ? Map.of() : e.values();
        for (AutomationRule r : rules) {
            if (!matches(r, e, link)) continue;
            for (int i = 0; i < r.getSteps().size(); i++) schedule(r, i, e, link, values);
            mongo.updateFirst(new Query(Criteria.where("_id").is(r.getId())), new Update().inc("runs", 1).set("lastRunAt", Instant.now()), AutomationRule.class);
        }
    }

    static boolean matches(AutomationRule r, ClinicEvent e, PatientClinicLink link) {
        if (r.getDoctorId() != null && !r.getDoctorId().isBlank() && !r.getDoctorId().equals(e.values() == null ? null : e.values().get("doctorId"))) return false;
        if (r.getTag() != null && !r.getTag().isBlank()) {
            return link != null && link.getTags() != null && link.getTags().contains(r.getTag());
        }
        return true;
    }

    private void schedule(AutomationRule r, int i, ClinicEvent e, PatientClinicLink link, Map<String, String> values) {
        AutomationRule.Step step = r.getSteps().get(i);
        var run = new AutomationRun();
        run.setRuleId(r.getId());
        run.setRuleName(r.getName());
        run.setOrganizationId(r.getOrganizationId());
        run.setClinicId(r.getClinicId());
        run.setSubjectKey(e.subjectKey());
        run.setPatientId(e.patientId());
        run.setPatientName(link == null || link.getDemographics() == null ? null : link.getDemographics().getFullName());
        run.setStepIndex(i);
        run.setAction(step.getAction());
        run.setValues(values);
        run.setCreatedAt(Instant.now());
        run.setRunAt(Instant.now().plus(Duration.ofMinutes(step.getDelayMinutes())));
        run.setExpireAt(Instant.now().plus(Duration.ofDays(180)));
        try {
            run = mongo.insert(run);
        } catch (DuplicateKeyException dup) {
            return; // this event already started this rule
        }
        jobs.enqueueAt(AutomationStepJob.TYPE, r.getOrganizationId(), r.getClinicId(), Map.of("runId", run.getId()), run.getRunAt());
    }

    void apply(TenantContext ctx, AutomationRule r, RuleInput in) {
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 100) throw invalid("Give the automation a name (up to 100 characters).");
        if (in.trigger() == null) throw invalid("Choose what starts the automation.");
        if ((in.trigger() == AutomationTrigger.INVOICE_OVERDUE || in.trigger() == AutomationTrigger.NO_VISIT_FOR_DAYS)
                && (in.days() == null || in.days() < 1 || in.days() > 730)) throw invalid("Enter the number of days (1 to 730).");
        List<AutomationRule.Step> steps = in.steps() == null ? List.of() : in.steps();
        if (steps.isEmpty() || steps.size() > MAX_STEPS) throw invalid("Add between 1 and " + MAX_STEPS + " steps.");
        for (AutomationRule.Step s : steps) {
            if (s.getAction() == null) throw invalid("Choose what each step does.");
            if (s.getDelayMinutes() < 0 || s.getDelayMinutes() > MAX_DELAY_MINUTES) throw invalid("A step can wait up to 60 days.");
            switch (s.getAction()) {
                case SEND_MESSAGE -> {
                    if (s.getChannels() == null || s.getChannels().isEmpty()) throw invalid("Choose how to send each message.");
                    if (s.getText() == null || s.getText().isBlank() || s.getText().length() > 600) throw invalid("Write each message (up to 600 characters).");
                    if (MessageRules.clinical(s.getText())) throw invalid("Automatic messages must not contain medical details (diagnoses, results, medicines). Keep them to reminders and invitations.");
                }
                case CREATE_TASK -> {
                    if (s.getText() == null || s.getText().isBlank() || s.getText().length() > 200) throw invalid("Write the task (up to 200 characters).");
                    if (s.getAssigneeId() != null && !s.getAssigneeId().isBlank() && members.findByClinicIdAndUserId(ctx.clinicId(), s.getAssigneeId()).isEmpty()) {
                        throw invalid("Choose someone who works at this clinic.");
                    }
                }
                case ADD_TAG -> { if (s.getTag() == null || s.getTag().isBlank() || s.getTag().length() > 30) throw invalid("Enter the label to add (up to 30 characters)."); }
                case SEND_SURVEY -> {
                    if (in.trigger() != AutomationTrigger.APPOINTMENT_COMPLETED) throw invalid("Surveys can only follow a completed appointment.");
                }
            }
        }
        r.setName(name);
        r.setTrigger(in.trigger());
        r.setActive(Boolean.TRUE.equals(in.active()));
        r.setDays(in.days());
        r.setDoctorId(in.doctorId() == null || in.doctorId().isBlank() ? null : in.doctorId());
        r.setTag(in.tag() == null || in.tag().isBlank() ? null : in.tag().strip());
        r.setSteps(new ArrayList<>(steps));
    }

    private AutomationRule require(TenantContext ctx, String id) {
        AutomationRule r = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), AutomationRule.class);
        if (r == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This automation was not found.");
        return r;
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }

    /** Channels exposed for typing convenience. */
    public static Set<PatientMessenger.Channel> channels(PatientMessenger.Channel... c) { return new LinkedHashSet<>(Arrays.asList(c)); }
}
