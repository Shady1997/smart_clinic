package com.smartclinic.tenancy.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.*;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.domain.PlatformUser;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.notifications.email.EmailService;
import com.smartclinic.tenancy.domain.*;
import com.smartclinic.tenancy.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class MembershipService {
    public record MemberView(String membershipId, String userId, String displayName, String email,
                             Set<String> roles, MembershipStatus status, Instant joinedAt, String position) {}
    public record InvitationView(String id, String email, Set<String> roles, Invitation.Status status, Instant expiresAt, String position) {}
    public record InvitationPreview(String organizationName, String clinicName, String email, Set<String> roles) {}

    private static final Duration INVITE_TTL = Duration.ofDays(7);

    private final ClinicMembershipRepository clinicMembers;
    private final InvitationRepository invitations;
    private final ClinicRepository clinics;
    private final OrganizationRepository orgs;
    private final PlatformUserRepository users;
    private final CustomRoleRepository customRoles;
    private final PermissionResolver resolver;
    private final EmailService email;
    private final AuditService audit;
    private final AppProperties props;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.billing.Entitlements> entitlementsProvider;

    public MembershipService(ClinicMembershipRepository clinicMembers, InvitationRepository invitations,
                             ClinicRepository clinics, OrganizationRepository orgs, PlatformUserRepository users,
                             CustomRoleRepository customRoles, PermissionResolver resolver, EmailService email,
                             AuditService audit, AppProperties props) {
        this.clinicMembers = clinicMembers;
        this.invitations = invitations;
        this.clinics = clinics;
        this.orgs = orgs;
        this.users = users;
        this.customRoles = customRoles;
        this.resolver = resolver;
        this.email = email;
        this.audit = audit;
        this.props = props;
    }

    public void invite(TenantContext ctx, String clinicId, String rawEmail, Set<String> roles) {
        invite(ctx, clinicId, rawEmail, roles, null);
    }

    public void invite(TenantContext ctx, String clinicId, String rawEmail, Set<String> roles, String position) {
        TenantGuard.sameClinic(ctx, clinicId);
        assertCanAssign(ctx, roles);
        createInvitation(ctx, clinicId, rawEmail, roles, roles.contains("DOCTOR") ? DoctorPositions.requireKnown(position) : null);
    }

    /**
     * Organization owners/admins add a doctor to one or more of the organization's clinics at once
     * (one invitation per clinic; the doctor accepts each from the email).
     */
    public void inviteDoctor(TenantContext ctx, String rawEmail, java.util.Collection<String> clinicIds, String position) {
        if (!ctx.has(Permission.ORG_MEMBER_MANAGE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You do not have permission to manage staff.");
        }
        if (clinicIds == null || clinicIds.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose at least one clinic.");
        String pos = DoctorPositions.requireKnown(position);
        for (String clinicId : new java.util.LinkedHashSet<>(clinicIds)) {
            clinics.findByIdAndOrganizationId(clinicId, ctx.organizationId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
            createInvitation(ctx, clinicId, rawEmail, Set.of("DOCTOR"), pos);
        }
    }

    /** Changes a doctor's position in every clinic of the organization. */
    public void setDoctorPosition(TenantContext ctx, String userId, String position) {
        if (!ctx.has(Permission.ORG_MEMBER_MANAGE) && !ctx.has(Permission.CLINIC_MEMBER_MANAGE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You do not have permission to manage staff.");
        }
        String pos = DoctorPositions.requireKnown(position);
        var ms = clinicMembers.findByOrganizationIdAndStatus(ctx.organizationId(), MembershipStatus.ACTIVE).stream()
                .filter(m -> m.getUserId().equals(userId) && m.getRoles().contains("DOCTOR"))
                .filter(m -> ctx.has(Permission.ORG_MEMBER_MANAGE) || m.getClinicId().equals(ctx.clinicId()))
                .toList();
        if (ms.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Member not found.");
        ms.forEach(m -> { m.setPosition(pos); clinicMembers.save(m); });
        audit.record("DOCTOR_POSITION_CHANGED", "PlatformUser", userId, AuditOutcome.SUCCESS, Map.of("position", pos == null ? "" : pos));
    }

    private void createInvitation(TenantContext ctx, String clinicId, String rawEmail, Set<String> roles, String position) {
        String em = rawEmail.trim().toLowerCase(Locale.ROOT);

        users.findByEmail(em).flatMap(u -> clinicMembers.findByClinicIdAndUserId(clinicId, u.getId()))
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .ifPresent(m -> { throw new BusinessException(ErrorCode.ALREADY_MEMBER, "This person already works in this clinic."); });
        if (invitations.existsByClinicIdAndEmailAndStatus(clinicId, em, Invitation.Status.PENDING)) {
            throw new BusinessException(ErrorCode.ALREADY_MEMBER, "An invitation is already pending for this email.");
        }
        checkSeatLimit(ctx.organizationId(), roles.contains("DOCTOR"));

        String token = Tokens.newToken();
        var inv = new Invitation();
        inv.setOrganizationId(ctx.organizationId());
        inv.setClinicId(clinicId);
        inv.setEmail(em);
        inv.setRoles(roles);
        inv.setTokenHash(Tokens.sha256(token));
        inv.setExpiresAt(Instant.now().plus(INVITE_TTL));
        inv.setInvitedBy(ctx.userId());
        inv.setPosition(position);
        inv = invitations.save(inv);

        var clinic = clinics.findByIdAndOrganizationId(clinicId, ctx.organizationId()).orElseThrow();
        String lang = users.findByEmail(em).map(PlatformUser::getPreferredLanguage)
                .orElseGet(() -> orgs.findById(ctx.organizationId()).map(o -> o.getDefaultLanguage()).orElse("ar"));
        email.send(em, "clinic-invitation", lang, Map.of("clinic", clinic.getName(),
                "link", props.web().baseUrl() + "/invitations/accept?token=" + token));
        audit.record("MEMBER_INVITED", "Invitation", inv.getId(), AuditOutcome.SUCCESS, Map.of("roles", roles));
    }

    /** Seats: active members of the organization plus pending invitations, doctors and other staff counted separately. */
    private void checkSeatLimit(String orgId, boolean doctor) {
        var active = clinicMembers.findByOrganizationIdAndStatus(orgId, MembershipStatus.ACTIVE);
        java.util.Set<String> doctors = new java.util.HashSet<>(), staff = new java.util.HashSet<>();
        active.forEach(m -> (m.getRoles().contains("DOCTOR") ? doctors : staff).add(m.getUserId()));
        staff.removeAll(doctors);
        long pending = invitations.findByOrganizationIdAndStatus(orgId, Invitation.Status.PENDING).stream()
                .filter(i -> i.getRoles().contains("DOCTOR") == doctor).count();
        entitlementsProvider.getObject().requireBelow(orgId,
                doctor ? com.smartclinic.billing.Entitlements.Limit.DOCTORS : com.smartclinic.billing.Entitlements.Limit.STAFF,
                (doctor ? doctors.size() : staff.size()) + pending);
    }

    public InvitationPreview preview(String token) {
        var inv = pending(token);
        var org = orgs.findById(inv.getOrganizationId()).orElseThrow(this::invalid);
        var clinic = clinics.findByIdAndOrganizationId(inv.getClinicId(), inv.getOrganizationId()).orElseThrow(this::invalid);
        return new InvitationPreview(org.getName(), clinic.getName(), inv.getEmail(), inv.getRoles());
    }

    @Transactional
    public void accept(String userId, String token) {
        var inv = pending(token);
        PlatformUser user = users.findById(userId).orElseThrow(this::invalid);
        if (!user.getEmail().equals(inv.getEmail())) {
            audit.recordScoped(userId, inv.getOrganizationId(), inv.getClinicId(), "INVITATION_ACCEPT", "Invitation",
                    inv.getId(), AuditOutcome.DENIED, Map.of("reason", "EMAIL_MISMATCH"));
            throw new BusinessException(ErrorCode.INVITATION_INVALID,
                    "This invitation was sent to a different email. Sign in with that account.");
        }
        var cm = clinicMembers.findByClinicIdAndUserId(inv.getClinicId(), userId).orElseGet(ClinicMembership::new);
        cm.setOrganizationId(inv.getOrganizationId());
        cm.setClinicId(inv.getClinicId());
        cm.setUserId(userId);
        cm.setRoles(inv.getRoles());
        cm.setStatus(MembershipStatus.ACTIVE);
        cm.setJoinedAt(Instant.now());
        if (inv.getPosition() != null) cm.setPosition(inv.getPosition());
        clinicMembers.save(cm);

        inv.setStatus(Invitation.Status.ACCEPTED);
        inv.setAcceptedBy(userId);
        invitations.save(inv);
        audit.recordScoped(userId, inv.getOrganizationId(), inv.getClinicId(), "INVITATION_ACCEPTED", "Invitation",
                inv.getId(), AuditOutcome.SUCCESS, Map.of());
    }

    public List<MemberView> members(TenantContext ctx, String clinicId) {
        TenantGuard.sameClinic(ctx, clinicId);
        var ms = clinicMembers.findByClinicIdAndStatusNot(clinicId, MembershipStatus.REMOVED);
        Map<String, PlatformUser> byId = users.findAllById(ms.stream().map(ClinicMembership::getUserId).toList())
                .stream().collect(Collectors.toMap(PlatformUser::getId, Function.identity()));
        return ms.stream().map(m -> {
            var u = byId.get(m.getUserId());
            return new MemberView(m.getId(), m.getUserId(), u == null ? null : u.getDisplayName(),
                    u == null ? null : u.getEmail(), m.getRoles(), m.getStatus(), m.getJoinedAt(), m.getPosition());
        }).toList();
    }

    public List<InvitationView> pendingInvitations(TenantContext ctx, String clinicId) {
        TenantGuard.sameClinic(ctx, clinicId);
        return invitations.findByClinicIdAndStatus(clinicId, Invitation.Status.PENDING).stream()
                .map(i -> new InvitationView(i.getId(), i.getEmail(), i.getRoles(), i.getStatus(), i.getExpiresAt(), i.getPosition()))
                .toList();
    }

    public void revokeInvitation(TenantContext ctx, String clinicId, String invitationId) {
        TenantGuard.sameClinic(ctx, clinicId);
        assertManager(ctx);
        var inv = invitations.findById(invitationId).filter(i -> i.getClinicId().equals(clinicId))
                .orElseThrow(this::invalid);
        inv.setStatus(Invitation.Status.REVOKED);
        invitations.save(inv);
        audit.record("INVITATION_REVOKED", "Invitation", inv.getId(), AuditOutcome.SUCCESS, Map.of());
    }

    public void updateRoles(TenantContext ctx, String clinicId, String membershipId, Set<String> roles) {
        TenantGuard.sameClinic(ctx, clinicId);
        assertCanAssign(ctx, roles);
        var m = clinicMembers.findByIdAndClinicId(membershipId, clinicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Member not found."));
        if (m.getUserId().equals(ctx.userId())) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You cannot change your own roles.");
        }
        assertCanAssign(ctx, m.getRoles()); // cannot edit someone more privileged than you
        var before = m.getRoles();
        m.setRoles(roles);
        clinicMembers.save(m);
        audit.record("MEMBER_ROLES_CHANGED", "ClinicMembership", m.getId(), AuditOutcome.SUCCESS,
                Map.of("before", before, "after", roles));
    }

    public void setStatus(TenantContext ctx, String clinicId, String membershipId, MembershipStatus status) {
        TenantGuard.sameClinic(ctx, clinicId);
        var m = clinicMembers.findByIdAndClinicId(membershipId, clinicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Member not found."));
        if (m.getUserId().equals(ctx.userId())) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You cannot deactivate yourself.");
        }
        assertCanAssign(ctx, m.getRoles());
        m.setStatus(status);
        clinicMembers.save(m);
        audit.record("MEMBER_STATUS_CHANGED", "ClinicMembership", m.getId(), AuditOutcome.SUCCESS,
                Map.of("status", status.name()));
    }

    /**
     * Anti-escalation rule: clinic managers and org admins may assign any clinic role;
     * anyone else holding ASSISTANT_MANAGE may only assign roles whose permissions they already have.
     */
    void assertCanAssign(TenantContext ctx, Set<String> roles) {
        if (roles == null || roles.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose at least one role.");
        }
        for (String r : roles) {
            boolean known = r.startsWith(CustomRole.PREFIX)
                    ? !customRoles.findByIdInAndOrganizationIdAndActiveTrue(
                            List.of(r.substring(CustomRole.PREFIX.length())), ctx.organizationId()).isEmpty()
                    : SystemRole.parse(r).filter(s -> s.scope() == PermissionScope.CLINIC).isPresent();
            if (!known) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Unknown role: " + r);
        }
        if (isManager(ctx)) return;
        if (!ctx.has(Permission.ASSISTANT_MANAGE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You do not have permission to manage staff.");
        }
        var granted = resolver.forClinicRoles(roles, ctx.organizationId(), ctx.clinicId());
        if (!ctx.permissions().containsAll(granted)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You cannot grant permissions you do not have.");
        }
    }

    private void assertManager(TenantContext ctx) {
        if (!isManager(ctx) && !ctx.has(Permission.ASSISTANT_MANAGE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You do not have permission to manage staff.");
        }
    }

    private static boolean isManager(TenantContext ctx) {
        return ctx.has(Permission.CLINIC_MEMBER_MANAGE) || ctx.has(Permission.ORG_MEMBER_MANAGE);
    }

    private Invitation pending(String token) {
        return invitations.findByTokenHash(Tokens.sha256(token))
                .filter(i -> i.getStatus() == Invitation.Status.PENDING && i.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(this::invalid);
    }

    private BusinessException invalid() {
        return new BusinessException(ErrorCode.INVITATION_INVALID, "This invitation is invalid or has expired.");
    }
}
