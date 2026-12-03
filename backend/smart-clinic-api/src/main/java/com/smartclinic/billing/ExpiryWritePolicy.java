package com.smartclinic.billing;

import java.util.List;
import java.util.regex.Pattern;

/**
 * What still works when an organization's subscription has expired (ADR-027): every read, plus finishing and
 * communicating. Everything else that writes is paused until renewal. Pure; unit-tested.
 */
public final class ExpiryWritePolicy {
    private static final List<Pattern> ALWAYS_ALLOWED = List.of(
            p("/api/v1/auth/.*"), p("/api/v1/me(/.*)?"), p("/api/v1/notifications(/.*)?"), p("/api/v1/payments(/.*)?"),
            p("/api/v1/organizations"), p("/api/v1/organizations/[^/]+/subscription(/.*)?"), p("/api/v1/invitations/.*"),
            p("/api/v1/mfa/.*"), p("/api/v1/security/.*"), p("/api/v1/organizations/[^/]+/settings"),
            // finishing and communicating
            p("/api/v1/visits/[^/]+/finalize"), p("/api/v1/prescriptions/[^/]+/(finalize|cancel)"),
            p("/api/v1/follow-ups/[^/]+/(messages|read|end|escalations/.*)"),
            p("/api/v1/chat/sessions/[^/]+/(messages|attachments|read|close|mute|unmute)"),
            p("/api/v1/appointments/[^/]+/(cancel|check-in|no-show)"),
            p("/api/v1/orders/[^/]+/(result|cancel)"),
            p("/api/v1/patients/[^/]+/consents(/.*)?"));

    private ExpiryWritePolicy() {}

    public static boolean allowed(String method, String path) {
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
        return ALWAYS_ALLOWED.stream().anyMatch(x -> x.matcher(path).matches());
    }

    private static Pattern p(String regex) { return Pattern.compile(regex); }
}
