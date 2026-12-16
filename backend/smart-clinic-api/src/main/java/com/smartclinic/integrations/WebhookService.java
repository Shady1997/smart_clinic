package com.smartclinic.integrations;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.automation.ClinicEvent;
import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.jobs.JobQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sends events to the clinic's webhooks: a JSON body with IDs and codes (never names or clinical text — the
 * receiver fetches details with its API key), signed with HMAC-SHA256, retried with backoff by the job worker,
 * and switched off after 20 failed deliveries in a row.
 */
@Service
public class WebhookService implements JobHandler {
    public record HookInput(String name, String url, List<String> events, Boolean active) {}
    public record CreatedHook(WebhookEndpoint endpoint, String secret) {}

    public static final String JOB = "WEBHOOK_DELIVERY";
    public static final List<String> EVENTS = List.of("appointment.booked", "appointment.cancelled", "appointment.completed", "appointment.no_show",
            "intake.submitted", "survey.low_score", "lab.critical_result");
    static final int DISABLE_AFTER = 20;
    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);

    private final MongoTemplate mongo;
    private final JobQueue jobs;
    private final FieldEncryptor crypto;
    private final ObjectMapper mapper;
    private final AuditService audit;
    private final boolean allowPrivate;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    public WebhookService(MongoTemplate mongo, JobQueue jobs, FieldEncryptor crypto, ObjectMapper mapper, AuditService audit,
                          @Value("${app.webhooks.allow-private:false}") boolean allowPrivate) {
        this.mongo = mongo;
        this.jobs = jobs;
        this.crypto = crypto;
        this.mapper = mapper;
        this.audit = audit;
        this.allowPrivate = allowPrivate;
    }

    public List<WebhookEndpoint> list(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId())).with(Sort.by("createdAt")), WebhookEndpoint.class);
    }

    public CreatedHook create(TenantContext ctx, HookInput in) {
        if (mongo.count(new Query(Criteria.where("clinicId").is(ctx.clinicId())), WebhookEndpoint.class) >= 10) throw invalid("A clinic can have up to 10 webhooks.");
        var w = new WebhookEndpoint();
        w.setOrganizationId(ctx.organizationId());
        w.setClinicId(ctx.clinicId());
        apply(w, in);
        String secret = "whsec_" + Tokens.newToken().replaceAll("[^A-Za-z0-9]", "");
        w.setSecretEncrypted(crypto.encrypt(secret));
        w = mongo.save(w);
        audit.record("WEBHOOK_CREATED", "WebhookEndpoint", w.getId(), AuditOutcome.SUCCESS, Map.of("host", hostOf(w.getUrl())));
        return new CreatedHook(w, secret);
    }

    public WebhookEndpoint update(TenantContext ctx, String id, HookInput in) {
        var w = require(ctx, id);
        apply(w, in);
        if (Boolean.TRUE.equals(in.active())) {
            w.setConsecutiveFailures(0);
            w.setDisabledReason(null);
        }
        return mongo.save(w);
    }

    public void delete(TenantContext ctx, String id) {
        mongo.remove(require(ctx, id));
        audit.record("WEBHOOK_DELETED", "WebhookEndpoint", id, AuditOutcome.SUCCESS, Map.of());
    }

    public List<WebhookDelivery> deliveries(TenantContext ctx, String id) {
        require(ctx, id);
        return mongo.find(new Query(Criteria.where("endpointId").is(id)).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(50), WebhookDelivery.class);
    }

    public void sendTest(TenantContext ctx, String id) {
        var w = require(ctx, id);
        queue(w, "ping", Map.of("message", "Test from Smart Clinic"));
    }

    private void apply(WebhookEndpoint w, HookInput in) {
        if (in == null) throw invalid("Enter the webhook address.");
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 80) throw invalid("Give the webhook a name (up to 80 characters).");
        w.setUrl(UrlGuard.check(in.url(), allowPrivate).toString());
        List<String> events = in.events() == null ? List.of() : in.events().stream().distinct().toList();
        if (events.isEmpty() || !EVENTS.containsAll(events)) throw invalid("Choose at least one event.");
        w.setName(name);
        w.setEvents(new ArrayList<>(events));
        if (in.active() != null) w.setActive(in.active());
    }

    // ── Producing events ──

    @EventListener
    public void on(ClinicEvent e) {
        String event = switch (e.trigger()) {
            case APPOINTMENT_BOOKED -> "appointment.booked";
            case APPOINTMENT_CANCELLED -> "appointment.cancelled";
            case APPOINTMENT_COMPLETED -> "appointment.completed";
            case APPOINTMENT_NO_SHOW -> "appointment.no_show";
            case INTAKE_SUBMITTED -> "intake.submitted";
            case SURVEY_LOW_SCORE -> "survey.low_score";
            default -> null;
        };
        if (event == null || e.clinicId() == null) return;
        Map<String, String> data = new LinkedHashMap<>();
        data.put("patientId", e.patientId());
        for (String k : List.of("appointmentId", "doctorId", "date", "time")) if (e.values() != null && e.values().get(k) != null) data.put(k, e.values().get(k));
        publish(event, e.clinicId(), data);
    }

    @EventListener
    public void on(WebhookEvent e) { publish(e.event(), e.clinicId(), e.data()); }

    void publish(String event, String clinicId, Map<String, String> data) {
        try {
            for (WebhookEndpoint w : mongo.find(new Query(Criteria.where("clinicId").is(clinicId).and("active").is(true).and("events").is(event)), WebhookEndpoint.class)) {
                queue(w, event, data);
            }
        } catch (RuntimeException ex) {
            log.warn("Webhook event {} not queued: {}", event, ex.getClass().getSimpleName());
        }
    }

    private void queue(WebhookEndpoint w, String event, Map<String, ?> data) {
        Map<String, Object> body = new LinkedHashMap<>();
        String id = "evt_" + UUID.randomUUID().toString().replace("-", "");
        body.put("id", id);
        body.put("event", event);
        body.put("occurredAt", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
        body.put("organizationId", w.getOrganizationId());
        body.put("clinicId", w.getClinicId());
        body.put("data", data);
        var d = new WebhookDelivery();
        d.setId(id);
        d.setEndpointId(w.getId());
        d.setClinicId(w.getClinicId());
        d.setEvent(event);
        d.setBody(mapper.writeValueAsString(body));
        d.setCreatedAt(Instant.now());
        d.setExpireAt(Instant.now().plus(30, ChronoUnit.DAYS));
        mongo.insert(d);
        jobs.enqueue(JOB, w.getOrganizationId(), w.getClinicId(), Map.of("deliveryId", id));
    }

    // ── Delivering (background job) ──

    @Override
    public String type() { return JOB; }

    @Override
    public void handle(BackgroundJob job) throws Exception {
        var d = mongo.findById(job.getPayload().get("deliveryId"), WebhookDelivery.class);
        if (d == null || d.getStatus() == WebhookDelivery.Status.DELIVERED) return;
        var w = mongo.findById(d.getEndpointId(), WebhookEndpoint.class);
        if (w == null || !w.isActive()) {
            d.setStatus(WebhookDelivery.Status.FAILED);
            d.setError("Webhook switched off or deleted");
            mongo.save(d);
            return;
        }
        d.setAttempts(d.getAttempts() + 1);
        long ts = Instant.now().getEpochSecond();
        String signature = "t=" + ts + ",v1=" + sign(crypto.decrypt(w.getSecretEncrypted()), ts + "." + d.getBody());
        int status;
        try {
            var req = HttpRequest.newBuilder(UrlGuard.check(w.getUrl(), allowPrivate)).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json").header("User-Agent", "SmartClinic-Webhooks/1")
                    .header("X-SmartClinic-Event", d.getEvent()).header("X-SmartClinic-Delivery", d.getId())
                    .header("X-SmartClinic-Signature", signature)
                    .POST(HttpRequest.BodyPublishers.ofString(d.getBody(), StandardCharsets.UTF_8)).build();
            status = http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (Exception e) {
            d.setError(e.getClass().getSimpleName());
            mongo.save(d);
            throw e;
        }
        d.setResponseCode(status);
        w.setLastDeliveryAt(Instant.now());
        w.setLastStatus(status);
        if (status >= 200 && status < 300) {
            d.setStatus(WebhookDelivery.Status.DELIVERED);
            d.setDeliveredAt(Instant.now());
            d.setError(null);
            w.setConsecutiveFailures(0);
            mongo.save(d);
            mongo.save(w);
            return;
        }
        d.setError("HTTP " + status);
        mongo.save(d);
        mongo.save(w);
        throw new IllegalStateException("Webhook answered HTTP " + status);
    }

    @Override
    public void onDead(BackgroundJob job) {
        var d = mongo.findById(job.getPayload().get("deliveryId"), WebhookDelivery.class);
        if (d == null) return;
        d.setStatus(WebhookDelivery.Status.FAILED);
        mongo.save(d);
        var w = mongo.findById(d.getEndpointId(), WebhookEndpoint.class);
        if (w == null) return;
        w.setConsecutiveFailures(w.getConsecutiveFailures() + 1);
        if (w.getConsecutiveFailures() >= DISABLE_AFTER) {
            w.setActive(false);
            w.setDisabledReason("Switched off after " + DISABLE_AFTER + " failed deliveries in a row");
        }
        mongo.save(w);
    }

    /** Receivers check: HMAC-SHA256(secret, timestamp + "." + body) in hex equals v1, and the timestamp is recent. */
    static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private WebhookEndpoint require(TenantContext ctx, String id) {
        var w = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), WebhookEndpoint.class);
        if (w == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This webhook was not found.");
        return w;
    }

    private static String hostOf(String url) {
        try { return java.net.URI.create(url).getHost(); } catch (Exception e) { return "?"; }
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
