package com.smartclinic.platform;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.service.ClinicSequenceService;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Help tickets between clinics and the platform team. Clinics are reminded not to put patient details in tickets;
 * the platform team sees only the ticket, never patient records.
 */
@Service
public class SupportService {
    public record TicketInput(String subject, SupportTicket.Category category, SupportTicket.Priority priority, String text) {}
    public record ReplyInput(String text, SupportTicket.Status status) {}

    private final MongoTemplate mongo;
    private final ClinicalAccess names;
    private final OrganizationRepository orgs;
    private final ClinicSequenceService sequences;
    private final NotificationService notifications;
    private final AuditService audit;

    public SupportService(MongoTemplate mongo, ClinicalAccess names, OrganizationRepository orgs, ClinicSequenceService sequences,
                          NotificationService notifications, AuditService audit) {
        this.mongo = mongo;
        this.names = names;
        this.orgs = orgs;
        this.sequences = sequences;
        this.notifications = notifications;
        this.audit = audit;
    }

    public List<SupportTicket> mine(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("organizationId").is(ctx.organizationId())).with(Sort.by(Sort.Direction.DESC, "lastActivityAt")).limit(200), SupportTicket.class);
    }

    public SupportTicket open(TenantContext ctx, TicketInput in) {
        String subject = in == null || in.subject() == null ? "" : in.subject().strip();
        if (subject.isEmpty() || subject.length() > 150) throw invalid("Write a short subject (up to 150 characters).");
        var t = new SupportTicket();
        t.setNumber("SUP-" + String.format("%06d", sequences.next("platform", "support-ticket")));
        t.setOrganizationId(ctx.organizationId());
        t.setOrganizationName(orgs.findById(ctx.organizationId()).map(o -> o.getName()).orElse(null));
        t.setClinicId(ctx.clinicId());
        t.setCreatedBy(ctx.userId());
        t.setCreatedByName(names.displayName(ctx.userId()));
        t.setSubject(subject);
        t.setCategory(in.category() == null ? SupportTicket.Category.OTHER : in.category());
        t.setPriority(in.priority() == null ? SupportTicket.Priority.NORMAL : in.priority());
        t.getMessages().add(message(ctx.userId(), false, in.text()));
        t.setLastActivityAt(Instant.now());
        t = mongo.save(t);
        audit.record("SUPPORT_TICKET_OPENED", "SupportTicket", t.getId(), AuditOutcome.SUCCESS, Map.of("number", t.getNumber()));
        return t;
    }

    public SupportTicket get(TenantContext ctx, String id) {
        var t = requireForOrg(ctx, id);
        if (t.isUnreadByClinic()) {
            t.setUnreadByClinic(false);
            t = mongo.save(t);
        }
        return t;
    }

    public SupportTicket replyAsClinic(TenantContext ctx, String id, ReplyInput in) {
        var t = requireForOrg(ctx, id);
        if (t.getStatus() == SupportTicket.Status.CLOSED) throw invalid("This ticket is closed. Open a new one.");
        t.getMessages().add(message(ctx.userId(), false, in == null ? null : in.text()));
        t.setStatus(in != null && in.status() == SupportTicket.Status.RESOLVED ? SupportTicket.Status.RESOLVED : SupportTicket.Status.OPEN);
        t.setUnreadBySupport(true);
        t.setLastActivityAt(Instant.now());
        return mongo.save(t);
    }

    // ── Platform team ──

    public List<SupportTicket> queue(boolean closed) {
        Criteria c = closed ? Criteria.where("status").in(SupportTicket.Status.RESOLVED, SupportTicket.Status.CLOSED)
                : Criteria.where("status").in(SupportTicket.Status.OPEN, SupportTicket.Status.WAITING_FOR_CLINIC);
        return mongo.find(new Query(c).with(Sort.by(Sort.Order.desc("unreadBySupport"), Sort.Order.asc("priority"), Sort.Order.desc("lastActivityAt"))).limit(300), SupportTicket.class);
    }

    public SupportTicket getAsSupport(String id) {
        var t = mongo.findById(id, SupportTicket.class);
        if (t == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This ticket was not found.");
        if (t.isUnreadBySupport()) {
            t.setUnreadBySupport(false);
            t = mongo.save(t);
        }
        return t;
    }

    public SupportTicket replyAsSupport(String supportUserId, String id, ReplyInput in) {
        var t = getAsSupport(id);
        if (in != null && in.text() != null && !in.text().isBlank()) {
            t.getMessages().add(message(supportUserId, true, in.text()));
            t.setUnreadByClinic(true);
            notifications.notify(t.getCreatedBy(), NotificationType.SUPPORT_REPLY, t.getOrganizationId(), t.getClinicId(),
                    Map.of("number", t.getNumber()), "/support");
        }
        t.setStatus(in == null || in.status() == null ? SupportTicket.Status.WAITING_FOR_CLINIC : in.status());
        t.setLastActivityAt(Instant.now());
        t = mongo.save(t);
        audit.record("SUPPORT_TICKET_ANSWERED", "SupportTicket", id, AuditOutcome.SUCCESS, Map.of("status", t.getStatus().name()));
        return t;
    }

    private SupportTicket.Message message(String userId, boolean fromSupport, String text) {
        String s = text == null ? "" : text.strip();
        if (s.isEmpty() || s.length() > 5000) throw invalid("Write your message (up to 5000 characters).");
        var m = new SupportTicket.Message();
        m.setAuthorId(userId);
        m.setAuthorName(fromSupport ? "Smart Clinic support" : names.displayName(userId));
        m.setFromSupport(fromSupport);
        m.setText(s);
        m.setAt(Instant.now());
        return m;
    }

    private SupportTicket requireForOrg(TenantContext ctx, String id) {
        var t = mongo.findOne(new Query(Criteria.where("_id").is(id).and("organizationId").is(ctx.organizationId())), SupportTicket.class);
        if (t == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This ticket was not found.");
        return t;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
