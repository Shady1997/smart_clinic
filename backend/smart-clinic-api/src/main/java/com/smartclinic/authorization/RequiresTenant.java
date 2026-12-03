package com.smartclinic.authorization;

import java.lang.annotation.*;

/** Endpoint needs a resolved organization (and optionally clinic) context but no specific permission. */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresTenant {
    boolean clinic() default false;
}
