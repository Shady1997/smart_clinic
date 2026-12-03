package com.smartclinic.tenancy.service;

import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;

/** Ensures path identifiers match the resolved context, so headers and URLs cannot disagree. */
public final class TenantGuard {
    private TenantGuard() {}

    public static void sameOrganization(TenantContext ctx, String organizationId) {
        if (!ctx.organizationId().equals(organizationId)) {
            throw new BusinessException(ErrorCode.TENANT_ACCESS_DENIED, "You do not have access to this workspace.");
        }
    }

    public static void sameClinic(TenantContext ctx, String clinicId) {
        if (ctx.clinicId() == null || !ctx.clinicId().equals(clinicId)) {
            throw new BusinessException(ErrorCode.TENANT_ACCESS_DENIED, "You do not have access to this clinic.");
        }
    }
}
