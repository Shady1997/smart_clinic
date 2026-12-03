package com.smartclinic.authorization;

import java.lang.annotation.*;

/**
 * Declares the permissions an endpoint requires (all of them). Enforced by
 * TenantContextInterceptor before the controller runs. Resource-level checks
 * (e.g. "is this patient linked to the active clinic?") still happen in services.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresPermission {
    Permission[] value();
}
