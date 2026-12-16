package com.smartclinic.ops.errors;

import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.web.RequestIdFilter;
import com.smartclinic.identity.service.AuthUser;
import com.smartclinic.identity.service.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.net.InetAddress;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends unexpected errors (server crashes and browser errors) to GlitchTip using the Sentry store protocol.
 * What is sent: the error type, a scrubbed message, the stack (code locations only), the request path, the
 * request id, and the user's and clinic's ids. Never request bodies, names, phone numbers or clinical text.
 * At most 60 reports a minute per API copy; reporting never slows down or breaks a request.
 */
@Component
public class ErrorReporter {
    private static final Logger log = LoggerFactory.getLogger(ErrorReporter.class);
    private static final int MAX_PER_MINUTE = 60;

    private final ErrorTrackingProperties props;
    private final ObjectMapper mapper;
    private final SentryDsn dsn;
    private final HttpClient http;
    private final ExecutorService sender;
    private final String serverName;
    private final AtomicInteger sentThisMinute = new AtomicInteger();
    private volatile long minute;

    public ErrorReporter(ErrorTrackingProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        SentryDsn parsed = null;
        if (props != null && props.on()) {
            try { parsed = SentryDsn.parse(props.dsn()); }
            catch (IllegalArgumentException e) { log.warn("Error tracking is off: {}", e.getMessage()); }
        }
        this.dsn = parsed;
        this.http = parsed == null ? null : HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        this.sender = parsed == null ? null : Executors.newSingleThreadExecutor(r -> { var t = new Thread(r, "error-reporter"); t.setDaemon(true); return t; });
        String host;
        try { host = InetAddress.getLocalHost().getHostName(); } catch (Exception e) { host = "api"; }
        this.serverName = host;
        if (parsed != null) log.info("Error tracking on: reports go to {}", parsed.storeUri().getHost());
    }

    public boolean enabled() { return dsn != null; }

    /** A server error. Called by the global error handler for unexpected exceptions. */
    public void report(Throwable ex, String method, String path) {
        if (!enabled() || !allow()) return;
        Map<String, Object> event = base("java");
        event.put("exception", Map.of("values", List.of(exception(ex))));
        if (path != null) event.put("request", Map.of("method", String.valueOf(method), "url", path));
        event.put("transaction", (method == null ? "" : method + " ") + (path == null ? "" : path));
        send(event);
    }

    public record ClientError(String type, String message, String stack, String path, String release, String userAgent) {}

    /** A browser error, forwarded by /api/v1/public/client-errors. */
    public void reportClient(ClientError e) {
        if (!enabled() || e == null || !allow()) return;
        Map<String, Object> event = base("javascript");
        Map<String, Object> exc = new LinkedHashMap<>();
        exc.put("type", clip(e.type() == null ? "Error" : e.type(), 100));
        exc.put("value", Scrubber.clean(e.message()));
        if (e.stack() != null) exc.put("stacktrace", Map.of("frames", jsFrames(e.stack())));
        event.put("exception", Map.of("values", List.of(exc)));
        if (e.path() != null) event.put("request", Map.of("url", clip(stripQuery(e.path()), 200)));
        if (e.release() != null) event.put("release", clip(e.release(), 60));
        Map<String, String> tags = castTags(event);
        tags.put("side", "browser");
        if (e.userAgent() != null) tags.put("browser", clip(e.userAgent(), 120));
        send(event);
    }

    private Map<String, Object> base(String platform) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("event_id", UUID.randomUUID().toString().replace("-", ""));
        ev.put("timestamp", Instant.now().toString());
        ev.put("level", "error");
        ev.put("platform", platform);
        ev.put("server_name", serverName);
        ev.put("environment", props.environment() == null || props.environment().isBlank() ? "production" : props.environment());
        if (props.release() != null && !props.release().isBlank()) ev.put("release", props.release());
        Map<String, String> tags = new LinkedHashMap<>();
        String req = MDC.get(RequestIdFilter.MDC_KEY);
        if (req != null) tags.put("request_id", req);
        TenantContexts.find().ifPresent(c -> {
            if (c.organizationId() != null) tags.put("organization_id", c.organizationId());
            if (c.clinicId() != null) tags.put("clinic_id", c.clinicId());
        });
        ev.put("tags", tags);
        CurrentUser.find().map(AuthUser::userId).ifPresent(id -> ev.put("user", Map.of("id", id)));
        return ev;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> castTags(Map<String, Object> ev) { return (Map<String, String>) ev.get("tags"); }

    static Map<String, Object> exception(Throwable ex) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("type", ex.getClass().getName());
        e.put("value", Scrubber.clean(ex.getMessage()));
        List<Map<String, Object>> frames = new ArrayList<>();
        StackTraceElement[] st = ex.getStackTrace();
        // Sentry wants the oldest call first; keep the 40 nearest the error.
        for (int i = Math.min(st.length, 40) - 1; i >= 0; i--) {
            StackTraceElement f = st[i];
            Map<String, Object> fr = new LinkedHashMap<>();
            fr.put("module", f.getClassName());
            fr.put("function", f.getMethodName());
            if (f.getFileName() != null) fr.put("filename", f.getFileName());
            if (f.getLineNumber() > 0) fr.put("lineno", f.getLineNumber());
            fr.put("in_app", f.getClassName().startsWith("com.smartclinic."));
            frames.add(fr);
        }
        e.put("stacktrace", Map.of("frames", frames));
        return e;
    }

    static List<Map<String, Object>> jsFrames(String stack) {
        List<Map<String, Object>> frames = new ArrayList<>();
        String[] lines = stack.split("\n");
        for (int i = Math.min(lines.length, 30) - 1; i >= 0; i--) {
            String l = lines[i].trim();
            if (l.isEmpty()) continue;
            frames.add(Map.of("function", clip(stripQuery(l), 200), "in_app", l.contains("/assets/")));
        }
        return frames;
    }

    private boolean allow() {
        long now = System.currentTimeMillis() / 60_000;
        if (now != minute) { minute = now; sentThisMinute.set(0); }
        return sentThisMinute.incrementAndGet() <= MAX_PER_MINUTE;
    }

    private void send(Map<String, Object> event) {
        try {
            String body = mapper.writeValueAsString(event);
            sender.execute(() -> {
                try {
                    var req = HttpRequest.newBuilder(dsn.storeUri()).timeout(Duration.ofSeconds(5))
                            .header("Content-Type", "application/json")
                            .header("X-Sentry-Auth", "Sentry sentry_version=7, sentry_client=smart-clinic/1.0, sentry_key=" + dsn.publicKey())
                            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                    var res = http.send(req, HttpResponse.BodyHandlers.discarding());
                    if (res.statusCode() >= 300) log.debug("Error tracking answered {}", res.statusCode());
                } catch (Exception ex) {
                    log.debug("Error report not sent: {}", ex.getClass().getSimpleName());
                }
            });
        } catch (RuntimeException ex) {
            log.debug("Error report not built: {}", ex.getClass().getSimpleName());
        }
    }

    private static String stripQuery(String s) {
        int q = s.indexOf('?');
        return q < 0 ? s : s.substring(0, q);
    }

    private static String clip(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max); }
}
