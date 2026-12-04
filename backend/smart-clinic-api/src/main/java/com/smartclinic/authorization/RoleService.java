package com.smartclinic.authorization;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RoleService {
    private final CustomRoleRepository roles;
    private final AuditService audit;
    private final MongoTemplate mongo;

    public RoleService(CustomRoleRepository roles, AuditService audit, MongoTemplate mongo) {
        this.roles = roles;
        this.audit = audit;
        this.mongo = mongo;
    }

    /** Removes a custom role. Refused while anyone (not removed) still has it, so nobody loses access by surprise. */
    public void delete(TenantContext ctx, String id) {
        var r = roles.findById(id).filter(x -> x.getOrganizationId().equals(ctx.organizationId()) && x.isActive())
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Role not found."));
        boolean inUse = mongo.exists(new Query(Criteria.where("organizationId").is(ctx.organizationId())
                .and("roles").is(r.code()).and("status").ne("REMOVED")), "clinic_memberships");
        if (inUse) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Some staff members still have this role. Change their roles first.");
        }
        r.setActive(false);
        roles.save(r);
        audit.record("ROLE_DELETED", "CustomRole", r.getId(), AuditOutcome.SUCCESS, Map.of("name", r.getName()));
    }

    public List<CustomRole> list(TenantContext ctx) {
        return roles.findByOrganizationIdAndActiveTrue(ctx.organizationId()).stream()
                .filter(r -> r.getClinicId() == null || r.getClinicId().equals(ctx.clinicId()))
                .toList();
    }

    public CustomRole create(TenantContext ctx, String name, String description, Set<Permission> perms, boolean clinicOnly) {
        validate(ctx, perms);
        var r = new CustomRole();
        r.setOrganizationId(ctx.organizationId());
        r.setClinicId(clinicOnly ? ctx.clinicId() : null);
        r.setName(name.trim());
        r.setDescription(description);
        r.setPermissions(EnumSet.copyOf(perms));
        r = roles.save(r);
        audit.record("ROLE_CREATED", "CustomRole", r.getId(), AuditOutcome.SUCCESS, Map.of("permissions", perms));
        return r;
    }

    public CustomRole update(TenantContext ctx, String id, String name, String description, Set<Permission> perms) {
        var r = roles.findById(id).filter(x -> x.getOrganizationId().equals(ctx.organizationId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Role not found."));
        validate(ctx, perms);
        var before = r.getPermissions();
        r.setName(name.trim());
        r.setDescription(description);
        r.setPermissions(EnumSet.copyOf(perms));
        r = roles.save(r);
        audit.record("ROLE_UPDATED", "CustomRole", r.getId(), AuditOutcome.SUCCESS,
                Map.of("before", before, "after", perms));
        return r;
    }

    private static void validate(TenantContext ctx, Set<Permission> perms) {
        if (perms == null || perms.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose at least one permission.");
        }
        for (Permission p : perms) {
            if (p.scope() != PermissionScope.CLINIC) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, p + " cannot be part of a clinic role.");
            }
            if (SystemRole.DOCTOR_ONLY.contains(p)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, p + " is reserved for doctors.");
            }
            if (!ctx.has(p)) {
                throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You cannot grant permissions you do not have.");
            }
        }
    }
}
