package com.smartclinic.tenancy.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.country.CountryRegistry;
import com.smartclinic.identity.domain.UserStatus;
import com.smartclinic.identity.domain.UserType;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.tenancy.domain.*;
import com.smartclinic.tenancy.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class OrganizationService {
    public record ClinicInput(String name, String city, String area, String street, String phone, String email,
                              String timezone, String specialtyCode, Boolean listedInDirectory) {}
    public record OrganizationInput(String name, OrganizationType type, String countryCode, String defaultLanguage,
                                    String timezone, ClinicInput firstClinic) {}
    public record Workspace(Organization organization, Set<String> organizationRoles, List<WorkspaceClinic> clinics) {}
    public record WorkspaceClinic(Clinic clinic, Set<String> roles) {}

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrganizationRepository orgs;
    private final ClinicRepository clinics;
    private final OrganizationMembershipRepository orgMembers;
    private final ClinicMembershipRepository clinicMembers;
    private final PlatformUserRepository users;
    private final CountryRegistry countries;
    private final AuditService audit;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.billing.SubscriptionService> subscriptionsProvider;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.billing.Entitlements> entitlementsProvider;

    public OrganizationService(OrganizationRepository orgs, ClinicRepository clinics,
                               OrganizationMembershipRepository orgMembers, ClinicMembershipRepository clinicMembers,
                               PlatformUserRepository users, CountryRegistry countries, AuditService audit) {
        this.orgs = orgs;
        this.clinics = clinics;
        this.orgMembers = orgMembers;
        this.clinicMembers = clinicMembers;
        this.users = users;
        this.countries = countries;
        this.audit = audit;
    }

    /** Workflows A and B: organization + owner membership + first clinic, atomically. */
    @Transactional
    public Workspace create(String userId, OrganizationInput in) {
        var user = users.findById(userId)
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED, "Sign in to continue."));
        if (user.getUserType() == UserType.PATIENT) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Patient accounts cannot create organizations.");
        }
        var country = countries.require(in.countryCode());

        var org = new Organization();
        org.setName(in.name().trim());
        org.setSlug(uniqueSlug(in.name()));
        org.setType(in.type());
        org.setCountryCode(country.code());
        org.setDefaultCurrency(country.currency());
        org.setDefaultLanguage(in.defaultLanguage() == null ? "ar" : in.defaultLanguage());
        org.setTimezone(in.timezone() == null ? country.defaultTimezone() : in.timezone());
        org.setOwnerUserId(userId);
        org.setStatus(OrganizationStatus.ACTIVE);
        org = orgs.save(org);

        var om = new OrganizationMembership();
        om.setOrganizationId(org.getId());
        om.setUserId(userId);
        om.setRoles(Set.of(SystemRole.ORG_OWNER.name()));
        om.setJoinedAt(Instant.now());
        orgMembers.save(om);

        var clinic = saveClinic(org, in.firstClinic());
        var roles = creatorClinicRoles(user.getUserType());
        addClinicMember(org.getId(), clinic.getId(), userId, roles);

        audit.recordScoped(userId, org.getId(), clinic.getId(), "ORGANIZATION_CREATED", "Organization", org.getId(),
                AuditOutcome.SUCCESS, Map.of("type", org.getType().name()));
        subscriptionsProvider.getObject().startTrial(org.getId());
        return new Workspace(org, om.getRoles(), List.of(new WorkspaceClinic(clinic, roles)));
    }

    @Transactional
    public Clinic createClinic(TenantContext ctx, ClinicInput in) {
        var org = orgs.findById(ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ORGANIZATION_NOT_FOUND, "Organization not found."));
        // Independent doctors may run several locations (e.g. Cairo and Alexandria); the plan sets how many.
        entitlementsProvider.getObject().requireBelow(org.getId(), com.smartclinic.billing.Entitlements.Limit.CLINICS,
                clinics.countByOrganizationId(org.getId()));
        var clinic = saveClinic(org, in);
        var user = users.findById(ctx.userId()).orElseThrow();
        addClinicMember(org.getId(), clinic.getId(), ctx.userId(), creatorClinicRoles(user.getUserType()));
        audit.record("CLINIC_CREATED", "Clinic", clinic.getId(), AuditOutcome.SUCCESS, Map.of());
        return clinic;
    }

    /** Show or hide the clinic from patients (directory and clinic page). Staff and existing patients are unaffected. */
    public Clinic setListed(TenantContext ctx, String clinicId, boolean listed) {
        TenantGuard.sameClinic(ctx, clinicId);
        var c = clinics.findByIdAndOrganizationId(clinicId, ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
        c.setListedInDirectory(listed);
        c = clinics.save(c);
        audit.record(listed ? "CLINIC_SHOWN" : "CLINIC_HIDDEN", "Clinic", c.getId(), AuditOutcome.SUCCESS, Map.of());
        return c;
    }

    public Clinic setWhatsappReminders(TenantContext ctx, String clinicId, boolean on) {
        TenantGuard.sameClinic(ctx, clinicId);
        var c = clinics.findByIdAndOrganizationId(clinicId, ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
        c.setWhatsappReminders(on);
        c = clinics.save(c);
        audit.record("CLINIC_WHATSAPP_" + (on ? "ON" : "OFF"), "Clinic", c.getId(), AuditOutcome.SUCCESS, Map.of());
        return c;
    }

    public Clinic updateClinic(TenantContext ctx, String clinicId, ClinicInput in) {
        TenantGuard.sameClinic(ctx, clinicId);
        var c = clinics.findByIdAndOrganizationId(clinicId, ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
        c.setName(in.name().trim());
        c.getAddress().setCity(in.city());
        c.getAddress().setArea(in.area());
        c.getAddress().setStreet(in.street());
        c.getContact().setPhone(in.phone());
        c.getContact().setEmail(in.email());
        if (in.timezone() != null) c.setTimezone(in.timezone());
        if (in.specialtyCode() != null) c.setSpecialtyCode(com.smartclinic.specialty.Specialties.requireKnown(in.specialtyCode()));
        if (in.listedInDirectory() != null) c.setListedInDirectory(in.listedInDirectory());
        c = clinics.save(c);
        audit.record("CLINIC_UPDATED", "Clinic", c.getId(), AuditOutcome.SUCCESS, Map.of());
        return c;
    }

    public Organization get(TenantContext ctx, String orgId) {
        TenantGuard.sameOrganization(ctx, orgId);
        return orgs.findById(orgId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORGANIZATION_NOT_FOUND, "Organization not found."));
    }

    public Organization updateName(TenantContext ctx, String orgId, String name, String language) {
        return updateDetails(ctx, orgId, name, language, null, null);
    }

    /**
     * Name, language, country and time zone. Changing the country also sets its currency for new invoices
     * (invoices already issued keep theirs). Clinics keep their own time zone.
     */
    public Organization updateDetails(TenantContext ctx, String orgId, String name, String language, String countryCode, String timezone) {
        var org = get(ctx, orgId);
        org.setName(name.trim());
        if (language != null) org.setDefaultLanguage(language);
        if (countryCode != null && !countryCode.isBlank() && !countryCode.equalsIgnoreCase(org.getCountryCode())) {
            var country = countries.require(countryCode.toUpperCase(java.util.Locale.ROOT));
            org.setCountryCode(country.code());
            org.setDefaultCurrency(country.currency());
            if (timezone == null || timezone.isBlank()) org.setTimezone(country.defaultTimezone());
        }
        if (timezone != null && !timezone.isBlank()) {
            try {
                org.setTimezone(java.time.ZoneId.of(timezone.strip()).getId());
            } catch (java.time.DateTimeException e) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Unknown time zone.");
            }
        }
        org = orgs.save(org);
        audit.record("ORGANIZATION_UPDATED", "Organization", orgId, AuditOutcome.SUCCESS, Map.of());
        return org;
    }

    public Organization updateSettings(TenantContext ctx, String orgId, boolean callerSessionHasMfa,
                                       Boolean requireMfa, Boolean allowPatientSelfRegistration) {
        return updateSettings(ctx, orgId, callerSessionHasMfa, requireMfa, allowPatientSelfRegistration, null, null);
    }

    public Organization updateSettings(TenantContext ctx, String orgId, boolean callerSessionHasMfa,
                                       Boolean requireMfa, Boolean allowPatientSelfRegistration, Boolean aiEnabled, Boolean allowExternalAi) {
        var org = get(ctx, orgId);
        var st = org.getSettings();
        Map<String, Object> changes = new LinkedHashMap<>();
        if (requireMfa != null && requireMfa != st.isRequireMfa()) {
            if (requireMfa && !callerSessionHasMfa) {
                // Prevents an owner from locking themselves (and everyone) out.
                throw new BusinessException(ErrorCode.MFA_REQUIRED,
                        "Turn on two-step verification for your own account before requiring it for everyone.");
            }
            st.setRequireMfa(requireMfa);
            changes.put("requireMfa", requireMfa);
        }
        if (allowPatientSelfRegistration != null && allowPatientSelfRegistration != st.isAllowPatientSelfRegistration()) {
            st.setAllowPatientSelfRegistration(allowPatientSelfRegistration);
            changes.put("allowPatientSelfRegistration", allowPatientSelfRegistration);
        }
        if (aiEnabled != null && aiEnabled != st.isAiEnabled()) {
            st.setAiEnabled(aiEnabled);
            changes.put("aiEnabled", aiEnabled);
        }
        if (allowExternalAi != null && allowExternalAi != st.isAllowExternalAi()) {
            st.setAllowExternalAi(allowExternalAi);
            changes.put("allowExternalAi", allowExternalAi);
        }
        org = orgs.save(org);
        if (!changes.isEmpty()) {
            audit.record("ORGANIZATION_SETTINGS_CHANGED", "Organization", orgId, AuditOutcome.SUCCESS, changes);
        }
        return org;
    }

    /** Clinics visible to the caller: all for org owners/admins, otherwise only membership clinics. */
    public List<WorkspaceClinic> visibleClinics(TenantContext ctx) {
        var memberships = clinicMembers.findByUserIdAndStatus(ctx.userId(), MembershipStatus.ACTIVE).stream()
                .filter(m -> m.getOrganizationId().equals(ctx.organizationId()))
                .collect(Collectors.toMap(ClinicMembership::getClinicId, ClinicMembership::getRoles));
        boolean admin = ctx.organizationRoles().contains(SystemRole.ORG_OWNER.name())
                || ctx.organizationRoles().contains(SystemRole.ORG_ADMIN.name());
        var list = admin ? clinics.findByOrganizationId(ctx.organizationId())
                : clinics.findByOrganizationIdAndIdIn(ctx.organizationId(), memberships.keySet());
        return list.stream().map(c -> new WorkspaceClinic(c, memberships.getOrDefault(c.getId(), Set.of()))).toList();
    }

    /** Everything the signed-in user can switch into. Used by the clinic switcher. */
    public List<Workspace> workspaces(String userId) {
        var orgRoles = orgMembers.findByUserIdAndStatus(userId, MembershipStatus.ACTIVE).stream()
                .collect(Collectors.toMap(OrganizationMembership::getOrganizationId, OrganizationMembership::getRoles));
        var clinicMs = clinicMembers.findByUserIdAndStatus(userId, MembershipStatus.ACTIVE);
        Set<String> orgIds = new LinkedHashSet<>(orgRoles.keySet());
        clinicMs.forEach(m -> orgIds.add(m.getOrganizationId()));

        List<Workspace> out = new ArrayList<>();
        for (Organization org : orgs.findAllById(orgIds)) {
            if (org.getStatus() != OrganizationStatus.ACTIVE) continue;
            Set<String> roles = orgRoles.getOrDefault(org.getId(), Set.of());
            boolean admin = roles.contains(SystemRole.ORG_OWNER.name()) || roles.contains(SystemRole.ORG_ADMIN.name());
            Map<String, Set<String>> byClinic = clinicMs.stream()
                    .filter(m -> m.getOrganizationId().equals(org.getId()))
                    .collect(Collectors.toMap(ClinicMembership::getClinicId, ClinicMembership::getRoles));
            var cl = admin ? clinics.findByOrganizationId(org.getId())
                    : clinics.findByOrganizationIdAndIdIn(org.getId(), byClinic.keySet());
            out.add(new Workspace(org, roles, cl.stream()
                    .map(c -> new WorkspaceClinic(c, byClinic.getOrDefault(c.getId(), Set.of()))).toList()));
        }
        return out;
    }

    private Clinic saveClinic(Organization org, ClinicInput in) {
        var c = new Clinic();
        c.setOrganizationId(org.getId());
        c.setName(in.name().trim());
        c.setCode(clinicCode(org.getCountryCode()));
        c.setCountryCode(org.getCountryCode());
        c.getAddress().setCity(in.city());
        c.getAddress().setArea(in.area());
        c.getAddress().setStreet(in.street());
        c.getContact().setPhone(in.phone());
        c.getContact().setEmail(in.email());
        c.setListedInDirectory(in.listedInDirectory() == null || in.listedInDirectory());
        c.setTimezone(in.timezone() == null ? org.getTimezone() : in.timezone());
        c.setCurrency(org.getDefaultCurrency());
        c.setSpecialtyCode(com.smartclinic.specialty.Specialties.requireKnown(in.specialtyCode()));
        return clinics.save(c);
    }

    private void addClinicMember(String orgId, String clinicId, String userId, Set<String> roles) {
        var cm = new ClinicMembership();
        cm.setOrganizationId(orgId);
        cm.setClinicId(clinicId);
        cm.setUserId(userId);
        cm.setRoles(roles);
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
    }

    private static Set<String> creatorClinicRoles(UserType type) {
        return type == UserType.DOCTOR
                ? Set.of(SystemRole.CLINIC_MANAGER.name(), SystemRole.DOCTOR.name())
                : Set.of(SystemRole.CLINIC_MANAGER.name());
    }

    private String uniqueSlug(String name) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFKD)
                .replaceAll("[^\\p{Alnum}]+", "-").replaceAll("(^-|-$)", "").toLowerCase(Locale.ROOT);
        // Arabic names normalize to non-ASCII alnum; keep slugs URL-safe ASCII.
        base = base.replaceAll("[^a-z0-9-]", "");
        if (base.length() < 3) base = "org";
        if (base.length() > 40) base = base.substring(0, 40);
        String slug = base;
        while (orgs.existsBySlug(slug)) slug = base + "-" + Integer.toString(RANDOM.nextInt(46656, 1679616), 36);
        return slug;
    }

    private static String clinicCode(String country) {
        return country + "-" + Integer.toString(RANDOM.nextInt(46656, 1679616), 36).toUpperCase(Locale.ROOT);
    }
}
