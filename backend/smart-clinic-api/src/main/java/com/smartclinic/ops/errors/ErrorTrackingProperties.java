package com.smartclinic.ops.errors;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Crash reports to GlitchTip (MIT, self-hosted; deploy/k8s/components/glitchtip) or any Sentry-compatible server.
 * Empty DSN = off. DSN format: https://PUBLIC_KEY@host/PROJECT_ID (from the project's settings in GlitchTip).
 */
@ConfigurationProperties(prefix = "app.error-tracking")
public record ErrorTrackingProperties(String dsn, String environment, String release) {
    public boolean on() { return dsn != null && !dsn.isBlank(); }
}
