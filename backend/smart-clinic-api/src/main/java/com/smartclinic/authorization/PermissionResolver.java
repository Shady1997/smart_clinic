package com.smartclinic.authorization;

import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class PermissionResolver {
    private final CustomRoleRepository customRoles;

    public PermissionResolver(CustomRoleRepository customRoles) { this.customRoles = customRoles; }

    /** Organization roles only contribute ORGANIZATION-scope permissions. */
    public Set<Permission> forOrganizationRoles(Collection<String> roles) {
        Set<Permission> out = EnumSet.noneOf(Permission.class);
        for (String r : roles) {
            SystemRole.parse(r).filter(sr -> sr.scope() == PermissionScope.ORGANIZATION)
                    .ifPresent(sr -> out.addAll(sr.permissions()));
        }
        return out;
    }

    /** Clinic roles (system + custom) only contribute CLINIC-scope permissions. */
    public Set<Permission> forClinicRoles(Collection<String> roles, String organizationId, String clinicId) {
        Set<Permission> out = EnumSet.noneOf(Permission.class);
        List<String> customIds = new ArrayList<>();
        for (String r : roles) {
            if (r.startsWith(CustomRole.PREFIX)) {
                customIds.add(r.substring(CustomRole.PREFIX.length()));
            } else {
                SystemRole.parse(r).filter(sr -> sr.scope() == PermissionScope.CLINIC)
                        .ifPresent(sr -> out.addAll(sr.permissions()));
            }
        }
        if (!customIds.isEmpty()) {
            for (CustomRole cr : customRoles.findByIdInAndOrganizationIdAndActiveTrue(customIds, organizationId)) {
                if (cr.getClinicId() != null && !cr.getClinicId().equals(clinicId)) continue;
                cr.getPermissions().stream()
                        .filter(p -> p.scope() == PermissionScope.CLINIC && !SystemRole.DOCTOR_ONLY.contains(p))
                        .forEach(out::add);
            }
        }
        return out;
    }
}
