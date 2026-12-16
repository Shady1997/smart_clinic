package com.smartclinic.ops;

/** Which public endpoints are rate-limited, and in which bucket. Pure; unit-tested. */
public final class RateLimitRules {
    private RateLimitRules() {}

    public static String bucket(String path) {
        if (path.startsWith("/api/v1/payments/webhooks/")) return "webhook";
        if (path.startsWith("/api/v1/public/client-errors")) return "client";
        // Self check-in and intake forms look people up by phone or link: limited like sign-in.
        if (path.startsWith("/api/v1/public/display/") && path.endsWith("/check-in")) return "auth";
        if (path.startsWith("/api/v1/public/intake/") || path.startsWith("/api/v1/public/surveys/")) return "auth";
        if (path.startsWith("/api/v1/public/sites/") && path.endsWith("/assistant")) return "client";
        if (path.startsWith("/api/v1/auth/") && !path.equals("/api/v1/auth/me") || path.equals("/api/v1/invitations/preview")) return "auth";
        return null;
    }
}
