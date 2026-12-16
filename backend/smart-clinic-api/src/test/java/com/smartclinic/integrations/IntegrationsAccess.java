package com.smartclinic.integrations;

import java.net.InetAddress;

/** Test access to package-private helpers. */
public final class IntegrationsAccess {
    private IntegrationsAccess() {}
    public static boolean isPrivate(InetAddress a) { return UrlGuard.isPrivate(a); }
    public static String sign(String secret, String payload) { return WebhookService.sign(secret, payload); }
}
