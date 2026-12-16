package com.smartclinic.breakglass;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.OrganizationMembershipRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class BreakGlassService {
    public record GrantInput(String patientId, String medicalRecordNumber, String reason, Integer minutes) {}
    public record ReviewInput(Boolean appropriate, String note) {}

    /** Read-only: what an emergency grant adds for the one patient. */
    public static final Set<Permission> GRANTED = EnumSet.of(Permission.PATIENT_VIEW, Permission.MEDICAL_HISTORY_VIEW,
            Permission.DOCUMENT_VIEW, Permission.DOCUMENT_DOWNLOAD);
    static final int MAX_MINUTES = 240;
    static final int MAX_ACTIVE = 3;

    private final MongoTemplate mongo;
    private final ClinicalAccess names;
    private final OrganizationMembershipRepository orgMembers;
    private final NotificationService notifications;
    private final AuditService audit;

    public BreakGlassService(MongoTemplate mongo, ClinicalAccess names, OrganizationMembershipRepository orgMembers,
                             NotificationService notifications, AuditService audit) {
        this.mongo = mongo;
        this.names = names;
        this.orgMembers = orgMembers;
        this.notifications = notifications;
        this.audit = audit;
    }

    public BreakGlassGrant open(TenantContext ctx, GrantInput in) {
        if (in == null || in.reason() == null || in.reason().strip().length() < 15) {
            throw invalid("Explain the emergency (at least 15 characters). Your administrators will read it.");
        }
        int minutes = in.minutes() == null ? 60 : in.minutes();
        if (minutes < 5 || minutes > MAX_MINUTES) throw invalid("Emergency access lasts from 5 to 240 minutes.");
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("status").is("ACTIVE");
        if (in.patientId() != null && !in.patientId().isBlank()) c = c.and("patientId").is(in.patientId());
        else if (in.medicalRecordNumber() != null && !in.medicalRecordNumber().isBlank()) c = c.and("medicalRecordNumber").is(in.medicalRecordNumber().strip());
        else throw invalid("Enter the patient's medical record number.");
        PatientClinicLink link = mongo.findOne(new Query(c), PatientClinicLink.class);
        if (link == null) throw new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "No patient with this record number at this clinic.");
        long active = mongo.count(new Query(Criteria.where("userId").is(ctx.userId()).and("expiresAt").gt(Instant.now()).and("endedAt").isNull()), BreakGlassGrant.class);
        if (active >= MAX_ACTIVE) throw invalid("You already have 3 emergency accesses open. Close one first.");

        var g = new BreakGlassGrant();
        g.setOrganizationId(ctx.organizationId());
        g.setClinicId(ctx.clinicId());
        g.setUserId(ctx.userId());
        g.setUserName(names.displayName(ctx.userId()));
        g.setPatientId(link.getPatientId());
        g.setPatientName(link.getDemographics() == null ? null : link.getDemographics().getFullName());
        g.setReason(in.reason().strip().length() > 1000 ? in.reason().strip().substring(0, 1000) : in.reason().strip());
        g.setGrantedAt(Instant.now());
        g.setExpiresAt(Instant.now().plus(Duration.ofMinutes(minutes)));
        g = mongo.save(g);
        audit.record("BREAK_GLASS_OPENED", "Patient", g.getPatientId(), AuditOutcome.SUCCESS, Map.of("grantId", g.getId(), "minutes", String.valueOf(minutes)));
        for (String adminId : admins(ctx.organizationId())) {
            if (adminId.equals(ctx.userId())) continue;
            notifications.notify(adminId, NotificationType.BREAK_GLASS_USED, ctx.organizationId(), ctx.clinicId(),
                    Map.of("user", String.valueOf(g.getUserName())), "/break-glass");
        }
        return g;
    }

    public List<BreakGlassGrant> mine(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("userId").is(ctx.userId()).and("clinicId").is(ctx.clinicId())
                .and("expiresAt").gt(Instant.now()).and("endedAt").isNull()), BreakGlassGrant.class);
    }

    public BreakGlassGrant close(TenantContext ctx, String id) {
        var g = mongo.findOne(new Query(Criteria.where("_id").is(id).and("userId").is(ctx.userId())), BreakGlassGrant.class);
        if (g == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This emergency access was not found.");
        if (g.getEndedAt() == null) {
            g.setEndedAt(Instant.now());
            g = mongo.save(g);
            audit.record("BREAK_GLASS_CLOSED", "Patient", g.getPatientId(), AuditOutcome.SUCCESS, Map.of("grantId", id));
        }
        return g;
    }

    public List<BreakGlassGrant> forReview(TenantContext ctx, boolean all) {
        Criteria c = Criteria.where("organizationId").is(ctx.organizationId());
        if (!all) c = c.and("reviewedAt").isNull();
        return mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "grantedAt")).limit(200), BreakGlassGrant.class);
    }

    public BreakGlassGrant review(TenantContext ctx, String id, ReviewInput in) {
        var g = mongo.findOne(new Query(Criteria.where("_id").is(id).and("organizationId").is(ctx.organizationId())), BreakGlassGrant.class);
        if (g == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This emergency access was not found.");
        if (g.getUserId().equals(ctx.userId())) throw invalid("Someone else must review your own emergency access.");
        if (in == null || in.appropriate() == null) throw invalid("Say whether the access was appropriate.");
        g.setAppropriate(in.appropriate());
        g.setReviewNote(in.note() == null || in.note().isBlank() ? null : in.note().strip());
        g.setReviewedAt(Instant.now());
        g.setReviewedByName(names.displayName(ctx.userId()));
        g = mongo.save(g);
        audit.record("BREAK_GLASS_REVIEWED", "BreakGlassGrant", id, in.appropriate() ? AuditOutcome.SUCCESS : AuditOutcome.DENIED, Map.of());
        return g;
    }

    /** Used by the tenant interceptor on every request that names a patient. */
    public boolean active(String userId, String clinicId, String patientId) {
        var g = mongo.findAndModify(new Query(Criteria.where("userId").is(userId).and("clinicId").is(clinicId).and("patientId").is(patientId)
                .and("expiresAt").gt(Instant.now()).and("endedAt").isNull()), new Update().inc("requests", 1), BreakGlassGrant.class);
        return g != null;
    }

    private List<String> admins(String orgId) {
        return mongo.find(new Query(Criteria.where("organizationId").is(orgId).and("status").is(MembershipStatus.ACTIVE)
                        .and("roles").in(SystemRole.ORG_OWNER.name(), SystemRole.ORG_ADMIN.name())),
                com.smartclinic.tenancy.domain.OrganizationMembership.class).stream().map(m -> m.getUserId()).toList();
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
