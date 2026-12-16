package com.smartclinic.tasks;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class StaffTaskService {
    public record TaskInput(String title, String details, String patientId, String assigneeId, Instant dueAt, StaffTask.Priority priority) {}
    public record Counts(long mineOpen, long unassignedOpen, long overdue) {}

    private final MongoTemplate mongo;
    private final PatientClinicLinkRepository links;
    private final PlatformUserRepository users;
    private final ClinicMembershipRepository members;
    private final NotificationService notifications;
    private final AuditService audit;

    public StaffTaskService(MongoTemplate mongo, PatientClinicLinkRepository links, PlatformUserRepository users,
                            ClinicMembershipRepository members, NotificationService notifications, AuditService audit) {
        this.mongo = mongo;
        this.links = links;
        this.users = users;
        this.members = members;
        this.notifications = notifications;
        this.audit = audit;
    }

    /** scope: mine (assigned to me or nobody), all, done. */
    public List<StaffTask> list(TenantContext ctx, String scope, String patientId) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId());
        if (patientId != null && !patientId.isBlank()) c = c.and("patientId").is(patientId);
        if ("done".equals(scope)) c = c.and("status").ne(StaffTask.Status.OPEN);
        else {
            c = c.and("status").is(StaffTask.Status.OPEN);
            if (!"all".equals(scope)) c = c.orOperator(Criteria.where("assigneeId").is(ctx.userId()), Criteria.where("assigneeId").isNull());
        }
        Sort sort = "done".equals(scope) ? Sort.by(Sort.Direction.DESC, "doneAt") : Sort.by(Sort.Order.asc("priority"), Sort.Order.asc("dueAt"), Sort.Order.asc("createdAt"));
        return mongo.find(new Query(c).with(sort).limit(300), StaffTask.class);
    }

    public Counts counts(TenantContext ctx) {
        Criteria open = Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(StaffTask.Status.OPEN);
        long mine = mongo.count(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(StaffTask.Status.OPEN).and("assigneeId").is(ctx.userId())), StaffTask.class);
        long unassigned = mongo.count(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(StaffTask.Status.OPEN).and("assigneeId").isNull()), StaffTask.class);
        long overdue = mongo.count(new Query(open.and("dueAt").lt(Instant.now())), StaffTask.class);
        return new Counts(mine, unassigned, overdue);
    }

    public StaffTask create(TenantContext ctx, TaskInput in) {
        var t = new StaffTask();
        t.setOrganizationId(ctx.organizationId());
        t.setClinicId(ctx.clinicId());
        apply(ctx, t, in);
        t = mongo.save(t);
        audit.record("TASK_CREATED", "StaffTask", t.getId(), AuditOutcome.SUCCESS, Map.of());
        notifyAssignee(t, ctx.userId());
        return t;
    }

    public StaffTask update(TenantContext ctx, String id, TaskInput in) {
        var t = require(ctx, id);
        String before = t.getAssigneeId();
        apply(ctx, t, in);
        t = mongo.save(t);
        if (t.getAssigneeId() != null && !t.getAssigneeId().equals(before)) notifyAssignee(t, ctx.userId());
        return t;
    }

    public StaffTask complete(TenantContext ctx, String id, boolean done, String note) {
        var t = require(ctx, id);
        t.setStatus(done ? StaffTask.Status.DONE : StaffTask.Status.OPEN);
        t.setDoneAt(done ? Instant.now() : null);
        t.setDoneBy(done ? ctx.userId() : null);
        t.setDoneNote(done && note != null && !note.isBlank() ? clip(note.strip(), 500) : null);
        t = mongo.save(t);
        audit.record(done ? "TASK_DONE" : "TASK_REOPENED", "StaffTask", id, AuditOutcome.SUCCESS, Map.of());
        return t;
    }

    public StaffTask cancel(TenantContext ctx, String id) {
        var t = require(ctx, id);
        t.setStatus(StaffTask.Status.CANCELLED);
        t.setDoneAt(Instant.now());
        t.setDoneBy(ctx.userId());
        return mongo.save(t);
    }

    /** Used by automations, surveys and the website assistant (no signed-in user). */
    public StaffTask system(String organizationId, String clinicId, StaffTask.Source source, String title, String details, String patientId,
                            String patientName, Instant dueAt, StaffTask.Priority priority, String ruleId, String contactPhone) {
        var t = new StaffTask();
        t.setOrganizationId(organizationId);
        t.setClinicId(clinicId);
        t.setSource(source);
        t.setTitle(clip(title, 200));
        t.setDetails(details == null ? null : clip(details, 2000));
        t.setPatientId(patientId);
        t.setPatientName(patientName);
        t.setDueAt(dueAt);
        t.setPriority(priority == null ? StaffTask.Priority.NORMAL : priority);
        t.setAutomationRuleId(ruleId);
        t.setContactPhone(contactPhone);
        return mongo.save(t);
    }

    private void apply(TenantContext ctx, StaffTask t, TaskInput in) {
        String title = in.title() == null ? "" : in.title().strip();
        if (title.isEmpty() || title.length() > 200) throw invalid("Write what needs doing (up to 200 characters).");
        t.setTitle(title);
        t.setDetails(in.details() == null || in.details().isBlank() ? null : clip(in.details().strip(), 2000));
        t.setDueAt(in.dueAt());
        t.setPriority(in.priority() == null ? StaffTask.Priority.NORMAL : in.priority());
        if (in.patientId() != null && !in.patientId().isBlank()) {
            var link = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), in.patientId(), "ACTIVE")
                    .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
            t.setPatientId(in.patientId());
            t.setPatientName(link.getDemographics() == null ? null : link.getDemographics().getFullName());
        } else {
            t.setPatientId(null);
            t.setPatientName(null);
        }
        if (in.assigneeId() != null && !in.assigneeId().isBlank()) {
            if (members.findByClinicIdAndUserId(ctx.clinicId(), in.assigneeId()).isEmpty()) throw invalid("Choose someone who works at this clinic.");
            t.setAssigneeId(in.assigneeId());
            t.setAssigneeName(users.findById(in.assigneeId()).map(u -> u.getDisplayName()).orElse(null));
        } else {
            t.setAssigneeId(null);
            t.setAssigneeName(null);
        }
    }

    private void notifyAssignee(StaffTask t, String byUserId) {
        if (t.getAssigneeId() == null || t.getAssigneeId().equals(byUserId)) return;
        notifications.notify(t.getAssigneeId(), NotificationType.STAFF_TASK_ASSIGNED, t.getOrganizationId(), t.getClinicId(),
                Map.of("title", t.getTitle()), "/tasks");
    }

    private StaffTask require(TenantContext ctx, String id) {
        StaffTask t = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), StaffTask.class);
        if (t == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This task was not found.");
        return t;
    }

    private static String clip(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }
    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
