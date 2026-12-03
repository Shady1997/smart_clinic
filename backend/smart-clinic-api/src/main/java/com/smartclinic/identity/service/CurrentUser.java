package com.smartclinic.identity.service;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public final class CurrentUser {
    private CurrentUser() {}

    public static Optional<AuthUser> find() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getPrincipal() instanceof AuthUser u) ? Optional.of(u) : Optional.empty();
    }

    public static AuthUser require() {
        return find().orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED, "Sign in to continue."));
    }
}
