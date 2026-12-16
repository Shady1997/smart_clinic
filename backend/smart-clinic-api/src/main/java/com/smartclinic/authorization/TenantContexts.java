package com.smartclinic.authorization;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Optional;

/** Request-bound access to the resolved TenantContext. Background jobs must carry their own context. */
public final class TenantContexts {
    static final String ATTR = TenantContext.class.getName();
    private TenantContexts() {}

    static void set(TenantContext ctx) {
        RequestAttributes a = RequestContextHolder.getRequestAttributes();
        if (a != null) a.setAttribute(ATTR, ctx, RequestAttributes.SCOPE_REQUEST);
    }

    /**
     * For the integration API only: binds the context the server built from a verified API key, so services and the
     * audit log see the key's clinic. Never call this with anything derived from request input alone.
     */
    public static void bindVerified(TenantContext ctx) { set(ctx); }

    public static Optional<TenantContext> find() {
        RequestAttributes a = RequestContextHolder.getRequestAttributes();
        return a == null ? Optional.empty()
                : Optional.ofNullable((TenantContext) a.getAttribute(ATTR, RequestAttributes.SCOPE_REQUEST));
    }

    public static TenantContext require() {
        return find().orElseThrow(() -> new BusinessException(ErrorCode.TENANT_CONTEXT_REQUIRED,
                "Select an organization to continue."));
    }

    public static TenantContext requireClinic() {
        var c = require();
        if (!c.hasClinic()) throw new BusinessException(ErrorCode.TENANT_CONTEXT_REQUIRED, "Select a clinic to continue.");
        return c;
    }
}
