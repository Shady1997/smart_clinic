package com.smartclinic.automation;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.messaging.PatientMessenger;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.surveys.SurveyService;
import com.smartclinic.tasks.StaffTask;
import com.smartclinic.tasks.StaffTaskService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;

/** Runs one scheduled automation step (background job AUTOMATION_STEP). Paused or deleted rules are skipped. */
@Component
public class AutomationStepJob implements JobHandler {
    public static final String TYPE = "AUTOMATION_STEP";
    private final MongoTemplate mongo;
    private final PatientMessenger messenger;
    private final StaffTaskService tasks;
    private final ObjectProvider<SurveyService> surveys;

    public AutomationStepJob(MongoTemplate mongo, PatientMessenger messenger, StaffTaskService tasks, ObjectProvider<SurveyService> surveys) {
        this.mongo = mongo;
        this.messenger = messenger;
        this.tasks = tasks;
        this.surveys = surveys;
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) {
        AutomationRun run = mongo.findById(job.getPayload().get("runId"), AutomationRun.class);
        if (run == null || run.getStatus() != AutomationRun.Status.SCHEDULED) return;
        AutomationRule rule = mongo.findById(run.getRuleId(), AutomationRule.class);
        if (rule == null || !rule.isActive() || run.getStepIndex() >= rule.getSteps().size()) {
            finish(run, AutomationRun.Status.SKIPPED, rule == null ? "Automation deleted" : "Automation paused");
            return;
        }
        AutomationRule.Step step = rule.getSteps().get(run.getStepIndex());
        try {
            String result = switch (step.getAction()) {
                case SEND_MESSAGE -> {
                    if (run.getPatientId() == null) yield "No patient";
                    var r = messenger.send(run.getOrganizationId(), run.getClinicId(), run.getPatientId(), step.getChannels(), step.getText(), run.getValues());
                    yield "Sent: " + r.queued() + (r.skipped().isEmpty() ? "" : " · not sent: " + r.skipped());
                }
                case CREATE_TASK -> {
                    var values = new java.util.HashMap<String, String>(run.getValues() == null ? java.util.Map.of() : run.getValues());
                    String full = run.getPatientName() == null ? "" : run.getPatientName().strip();
                    values.putIfAbsent("firstName", full.isEmpty() ? "" : full.split("\\s+")[0]);
                    var t = tasks.system(run.getOrganizationId(), run.getClinicId(), StaffTask.Source.AUTOMATION, PatientMessenger.fill(step.getText(), values), rule.getName(),
                            run.getPatientId(), run.getPatientName(), Instant.now().plus(Duration.ofDays(1)), StaffTask.Priority.NORMAL, rule.getId(), null);
                    if (step.getAssigneeId() != null && !step.getAssigneeId().isBlank()) {
                        t.setAssigneeId(step.getAssigneeId());
                        mongo.save(t);
                    }
                    yield "Task created";
                }
                case SEND_SURVEY -> {
                    var s = surveys.getIfAvailable();
                    String appt = run.getValues() == null ? null : run.getValues().get("appointmentId");
                    if (s == null || appt == null) yield "No appointment";
                    var channels = step.getChannels() == null || step.getChannels().isEmpty()
                            ? new LinkedHashSet<>(java.util.List.of(PatientMessenger.Channel.IN_APP)) : step.getChannels();
                    yield s.requestFor(run.getOrganizationId(), run.getClinicId(), appt, channels) ? "Survey sent" : "Survey already sent";
                }
                case ADD_TAG -> {
                    PatientClinicLink link = mongo.findOne(new Query(Criteria.where("clinicId").is(run.getClinicId()).and("patientId").is(run.getPatientId())
                            .and("status").is("ACTIVE")), PatientClinicLink.class);
                    if (link == null) yield "No patient";
                    var tags = new ArrayList<>(link.getTags() == null ? java.util.List.<String>of() : link.getTags());
                    if (!tags.contains(step.getTag()) && tags.size() < 10) tags.add(step.getTag());
                    link.setTags(tags);
                    mongo.save(link);
                    yield "Label added";
                }
            };
            finish(run, AutomationRun.Status.DONE, result);
        } catch (RuntimeException e) {
            finish(run, AutomationRun.Status.FAILED, e.getClass().getSimpleName());
            throw e;
        }
    }

    private void finish(AutomationRun run, AutomationRun.Status status, String result) {
        run.setStatus(status);
        run.setDoneAt(Instant.now());
        run.setResult(result == null ? null : result.length() > 300 ? result.substring(0, 300) : result);
        mongo.save(run);
    }
}
