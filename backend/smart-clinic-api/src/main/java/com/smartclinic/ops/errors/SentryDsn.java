package com.smartclinic.ops.errors;

import java.net.URI;

/** A parsed Sentry/GlitchTip DSN. */
public record SentryDsn(String publicKey, URI storeUri) {
    public static SentryDsn parse(String dsn) {
        URI u = URI.create(dsn.trim());
        String key = u.getUserInfo();
        String path = u.getPath() == null ? "" : u.getPath();
        int slash = path.lastIndexOf('/');
        String project = slash >= 0 ? path.substring(slash + 1) : path;
        String prefix = slash > 0 ? path.substring(0, slash) : "";
        if (key == null || key.isBlank() || project.isBlank()) throw new IllegalArgumentException("ERROR_TRACKING_DSN must look like https://KEY@host/PROJECT_ID");
        String publicKey = key.contains(":") ? key.substring(0, key.indexOf(':')) : key;
        String port = u.getPort() > 0 ? ":" + u.getPort() : "";
        return new SentryDsn(publicKey, URI.create(u.getScheme() + "://" + u.getHost() + port + prefix + "/api/" + project + "/store/"));
    }
}
