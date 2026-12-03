package com.smartclinic.identity.service;

/**
 * Authenticated principal. Carries identity only — never tenant authority.
 * mfa = this session completed two-step verification (checked against org policy).
 */
public record AuthUser(String userId, String email, boolean platformAdmin, boolean mfa) {}
