package com.smartclinic.authorization;

import java.util.Set;

/** Trusted, server-resolved context (blueprint 5.1). Never built from client input alone. */
public record TenantContext(
        String userId,
        String organizationId,
        String clinicId,
        String countryCode,
        Set<Permission> permissions,
        Set<String> organizationRoles,
        Set<String> clinicRoles) {

    public boolean has(Permission p) { return permissions.contains(p); }
    public boolean hasClinic() { return clinicId != null; }
}
