package com.smartclinic.ops;

/** Which public endpoints are rate-limited, and in which bucket. Pure; unit-tested. */
public final class RateLimitRules {
    private RateLimitRules() {}

    public static String bucket(String path) {
        if (path.startsWith("/api/v1/payments/webhooks/")) return "webhook";
        if (path.startsWith("/api/v1/auth/") && !path.equals("/api/v1/auth/me") || path.equals("/api/v1/invitations/preview")) return "auth";
        return null;
    }
}
