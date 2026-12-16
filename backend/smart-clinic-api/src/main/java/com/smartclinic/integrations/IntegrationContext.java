package com.smartclinic.integrations;

import com.smartclinic.authorization.TenantContext;

import java.util.List;

/** The caller of the integration API: which key, which clinic, which scopes. */
public record IntegrationContext(String keyId, String keyName, String organizationId, String clinicId, String countryCode, List<String> scopes) {
    public static final String ATTR = IntegrationContext.class.getName();

    public boolean allows(String scope) { return scopes.contains(scope); }

    /** A tenant context for the clinic's services, with only the permissions the key's scopes give. */
    public TenantContext tenant() {
        return new TenantContext("apikey:" + keyId, organizationId, clinicId, countryCode, Scopes.permissions(scopes), java.util.Set.of(), java.util.Set.of());
    }
}
