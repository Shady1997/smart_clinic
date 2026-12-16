package com.smartclinic.authorization;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.service.AuthUser;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.tenancy.domain.*;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.OrganizationMembershipRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.*;

/**
 * Implements blueprint 5.1: authenticate → resolve org → resolve clinic → load
 * memberships → verify action → attach trusted context. Header values are only
 * a *selection*; authority always comes from the membership collections.
 */
@Component
public class TenantContextInterceptor implements HandlerInterceptor {
    public static final String ORG_HEADER = "X-Organization-Id";
    public static final String CLINIC_HEADER = "X-Clinic-Id";

    private final OrganizationRepository orgs;
    private final ClinicRepository clinics;
    private final OrganizationMembershipRepository orgMembers;
    private final ClinicMembershipRepository clinicMembers;
    private final PermissionResolver resolver;
    private final AuditService audit;
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.breakglass.BreakGlassService> breakGlass;

    @org.springframework.beans.factory.annotation.Autowired
    void setBreakGlass(org.springframework.beans.factory.ObjectProvider<com.smartclinic.breakglass.BreakGlassService> p) { this.breakGlass = p; }

    public TenantContextInterceptor(OrganizationRepository orgs, ClinicRepository clinics,
                                    OrganizationMembershipRepository orgMembers,
                                    ClinicMembershipRepository clinicMembers, PermissionResolver resolver,
                                    AuditService audit) {
        this.orgs = orgs;
        this.clinics = clinics;
        this.orgMembers = orgMembers;
        this.clinicMembers = clinicMembers;
        this.resolver = resolver;
        this.audit = audit;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if (!(handler instanceof HandlerMethod hm)) return true;

        RequiresPermission rp = find(hm, RequiresPermission.class);
        RequiresTenant rt = find(hm, RequiresTenant.class);
        Set<Permission> required = rp == null ? Set.of() : EnumSet.copyOf(Arrays.asList(rp.value()));
        boolean needsOrg = rp != null || rt != null;
        boolean needsClinic = (rt != null && rt.clinic())
                || required.stream().anyMatch(p -> p.scope() == PermissionScope.CLINIC);

        // Endpoints that don't declare a tenant need ignore the headers entirely, so a stale
        // selection in the browser can never block sign-in or the workspace switcher.
        if (!needsOrg) return true;

        String orgId = trimToNull(req.getHeader(ORG_HEADER));
        String clinicId = trimToNull(req.getHeader(CLINIC_HEADER));
        Optional<AuthUser> user = CurrentUser.find();

        if (orgId == null) {
            throw new BusinessException(ErrorCode.TENANT_CONTEXT_REQUIRED, "Select an organization to continue.");
        }
        if (user.isEmpty()) return true; // Spring Security already rejected protected routes.

        TenantContext ctx = resolve(user.get(), orgId, clinicId);
        ctx = withEmergencyAccess(req, ctx, required);
        TenantContexts.set(ctx);

        if (needsClinic && !ctx.hasClinic()) {
            throw new BusinessException(ErrorCode.TENANT_CONTEXT_REQUIRED, "Select a clinic to continue.");
        }
        for (Permission p : required) {
            if (!ctx.has(p)) {
                audit.record("PERMISSION_CHECK", "Endpoint", hm.getMethod().getName(), AuditOutcome.DENIED,
                        Map.of("permission", p.name()));
                throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You do not have permission for this action.");
            }
        }
        return true;
    }

    /**
     * Break-glass: a person with an open emergency access to this patient gets read-only clinical permissions for
     * requests about that patient only (the patient's id is in the address). Every such request is audited.
     */
    @SuppressWarnings("unchecked")
    private TenantContext withEmergencyAccess(HttpServletRequest req, TenantContext ctx, Set<Permission> required) {
        if (!ctx.hasClinic() || breakGlass == null || ctx.permissions().containsAll(required)) return ctx;
        var vars = (Map<String, String>) req.getAttribute(org.springframework.web.servlet.HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars == null) return ctx;
        String patientId = vars.get("patientId");
        if (patientId == null && req.getRequestURI().startsWith("/api/v1/patients/")) patientId = vars.get("id");
        if (patientId == null) return ctx;
        var service = breakGlass.getIfAvailable();
        if (service == null || !service.active(ctx.userId(), ctx.clinicId(), patientId)) return ctx;
        Set<Permission> perms = EnumSet.noneOf(Permission.class);
        perms.addAll(ctx.permissions());
        perms.addAll(com.smartclinic.breakglass.BreakGlassService.GRANTED);
        audit.recordScoped(ctx.userId(), ctx.organizationId(), ctx.clinicId(), "BREAK_GLASS_ACCESS", "Patient", patientId, AuditOutcome.SUCCESS,
                Map.of("path", req.getRequestURI()));
        return new TenantContext(ctx.userId(), ctx.organizationId(), ctx.clinicId(), ctx.countryCode(), Collections.unmodifiableSet(perms),
                ctx.organizationRoles(), ctx.clinicRoles());
    }

    private TenantContext resolve(AuthUser user, String orgId, String clinicId) {
        String userId = user.userId();
        Organization org = orgs.findById(orgId).orElseThrow(() -> deny(userId, orgId, clinicId, "ORG_UNAVAILABLE"));
        if (org.getStatus() == OrganizationStatus.SUSPENDED) {
            throw new BusinessException(ErrorCode.ORGANIZATION_SUSPENDED,
                    "This organization's account is suspended. Please contact Smart Clinic support.");
        }
        if (org.getStatus() != OrganizationStatus.ACTIVE) throw deny(userId, orgId, clinicId, "ORG_UNAVAILABLE");

        var orgMembership = orgMembers.findByOrganizationIdAndUserIdAndStatus(orgId, userId, MembershipStatus.ACTIVE);
        Set<String> orgRoles = orgMembership.map(OrganizationMembership::getRoles).orElse(Set.of());

        Set<String> clinicRoles = Set.of();
        if (clinicId != null) {
            Clinic clinic = clinics.findByIdAndOrganizationId(clinicId, orgId)
                    .filter(c -> c.getStatus() == OrganizationStatus.ACTIVE)
                    .orElseThrow(() -> deny(userId, orgId, clinicId, "CLINIC_NOT_IN_ORG"));
            var cm = clinicMembers.findByClinicIdAndUserIdAndStatus(clinic.getId(), userId, MembershipStatus.ACTIVE);
            if (cm.isPresent()) {
                clinicRoles = cm.get().getRoles();
            } else if (!isOrgAdmin(orgRoles)) {
                throw deny(userId, orgId, clinicId, "NO_CLINIC_MEMBERSHIP");
            }
            // Org owners/admins may open a clinic for administration but gain no clinical permissions from that.
        } else if (orgMembership.isEmpty()) {
            boolean anyClinicMembership = clinicMembers.findByUserIdAndStatus(userId, MembershipStatus.ACTIVE).stream()
                    .anyMatch(m -> m.getOrganizationId().equals(orgId));
            if (!anyClinicMembership) throw deny(userId, orgId, null, "NO_ORG_MEMBERSHIP");
        }

        // Organization policy check happens after membership, so non-members still get the generic denial.
        if (org.getSettings() != null && org.getSettings().isRequireMfa() && !user.mfa()) {
            audit.recordScoped(userId, orgId, clinicId, "TENANT_ACCESS", "Tenant", orgId, AuditOutcome.DENIED,
                    Map.of("reason", "MFA_REQUIRED"));
            throw new BusinessException(ErrorCode.MFA_REQUIRED,
                    "This organization requires two-step verification. Turn it on in Security, then sign in again.");
        }

        Set<Permission> perms = EnumSet.noneOf(Permission.class);
        perms.addAll(resolver.forOrganizationRoles(orgRoles));
        if (clinicId != null) perms.addAll(resolver.forClinicRoles(clinicRoles, orgId, clinicId));

        return new TenantContext(userId, orgId, clinicId, org.getCountryCode(),
                Collections.unmodifiableSet(perms), Set.copyOf(orgRoles), Set.copyOf(clinicRoles));
    }

    private static boolean isOrgAdmin(Set<String> roles) {
        return roles.contains(SystemRole.ORG_OWNER.name()) || roles.contains(SystemRole.ORG_ADMIN.name());
    }

    private BusinessException deny(String userId, String orgId, String clinicId, String reason) {
        // Same response whether the tenant does not exist or the user lacks access, to prevent enumeration.
        audit.recordScoped(userId, orgId, clinicId, "TENANT_ACCESS", "Tenant", clinicId != null ? clinicId : orgId,
                AuditOutcome.DENIED, Map.of("reason", reason));
        return new BusinessException(ErrorCode.TENANT_ACCESS_DENIED, "You do not have access to this workspace.");
    }

    private static <A extends java.lang.annotation.Annotation> A find(HandlerMethod hm, Class<A> type) {
        A a = AnnotatedElementUtils.findMergedAnnotation(hm.getMethod(), type);
        return a != null ? a : AnnotatedElementUtils.findMergedAnnotation(hm.getBeanType(), type);
    }

    private static String trimToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
