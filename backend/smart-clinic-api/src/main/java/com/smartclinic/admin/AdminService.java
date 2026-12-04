package com.smartclinic.admin;

import com.smartclinic.ai.provider.AiModelProvider;
import com.smartclinic.ai.service.AiSuggestion;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.billing.*;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.followup.FollowUpEscalation;
import com.smartclinic.followup.FollowUpMessage;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.medications.MedicationDataset;
import com.smartclinic.payments.domain.PaymentStatus;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.payments.service.GatewayRegistry;
import com.smartclinic.tenancy.domain.Organization;
import com.smartclinic.tenancy.domain.OrganizationStatus;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Super-admin portal (Epic 16). Works with counts and operational metadata only: no patient names,
 * clinical content or messages are ever returned (blueprint: platform staff have no PHI access by default).
 */
@Service
public class AdminService {
    public record Overview(Map<String, Long> organizations, long clinics, long staffUsers, long patientUsers, long patients,
                           Map<String, Long> subscriptionsByStatus, Map<String, Long> activeByPlan, Map<String, Long> monthlyRevenueByCurrency,
                           long trialsEndingIn7Days, Map<String, Long> payments30dByCurrency, long aiRequests30d, long deadJobs,
                           long openUrgentEscalations, long rejectedWebhooks24h) {}
    public record OrgRow(String id, String name, String countryCode, String type, String status, String planCode, String subscriptionStatus,
                         Instant periodEnd, long clinics, long members, Instant createdAt) {}
    public record OrgDetail(Organization organization, String ownerName, String ownerEmail, Subscription subscription,
                            SubscriptionService.Usage usage, List<ClinicRow> clinics, List<Invoice> invoices, List<Map<String, Object>> adminActions) {}
    public record ClinicRow(String id, String name, String city, String specialtyCode, Instant createdAt) {}
    public record AiRow(String task, String routing, long requests, long failed, long itemsDecided, long accepted, long rejected,
                        long unsupportedItems, long items, long withUnknownRefs, double avgLatencyMs) {}
    public record AiQuality(int days, List<AiRow> rows, long followUpBotAnswers, long followUpForwarded, List<Map<String, Object>> recentFailures) {}
    public record JobsView(Map<String, Long> byStatus, List<Map<String, Object>> byType, List<BackgroundJob> dead, Instant oldestPendingDue) {}
    public record SystemView(Map<String, Object> health, Map<String, Object> configuration, List<MedicationDataset> drugData) {}

    private final MongoTemplate mongo;
    private final SubscriptionService subscriptions;
    private final PlanCatalog catalog;
    private final AuditService audit;
    private final StringRedisTemplate redis;
    private final List<AiModelProvider> aiProviders;
    private final GatewayRegistry gateways;
    private final AppProperties props;

    public AdminService(MongoTemplate mongo, SubscriptionService subscriptions, PlanCatalog catalog, AuditService audit, StringRedisTemplate redis,
                        List<AiModelProvider> aiProviders, GatewayRegistry gateways, AppProperties props) {
        this.mongo = mongo;
        this.subscriptions = subscriptions;
        this.catalog = catalog;
        this.audit = audit;
        this.redis = redis;
        this.aiProviders = aiProviders;
        this.gateways = gateways;
        this.props = props;
    }

    // ===================== overview =====================

    public Overview overview() {
        Instant now = Instant.now(), d30 = now.minus(Duration.ofDays(30));
        Map<String, Long> orgs = new LinkedHashMap<>();
        for (OrganizationStatus st : OrganizationStatus.values()) orgs.put(st.name(), count("organizations", Criteria.where("status").is(st)));
        Map<String, Long> subsByStatus = new LinkedHashMap<>(), byPlan = new TreeMap<>(), mrr = new TreeMap<>();
        long trialsEnding = 0;
        for (Subscription s : mongo.findAll(Subscription.class)) {
            subsByStatus.merge(s.getStatus().name(), 1L, Long::sum);
            if (s.getStatus() == Subscription.Status.ACTIVE) {
                byPlan.merge(s.getPlanCode(), 1L, Long::sum);
                if (!s.isComplimentary() && s.getCycle() != null) {
                    catalog.find(s.getPlanCode()).flatMap(p -> p.price(s.getCurrency(), s.getCycle()))
                            .ifPresent(price -> mrr.merge(s.getCurrency(), s.getCycle() == PlanCatalog.Cycle.YEARLY ? price / 12 : price, Long::sum));
                }
            }
            if (s.getStatus() == Subscription.Status.TRIALING && s.getTrialEndsAt() != null && s.getTrialEndsAt().isBefore(now.plus(Duration.ofDays(7)))) trialsEnding++;
        }
        Map<String, Long> payments = new TreeMap<>();
        mongo.find(new Query(Criteria.where("status").in(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED).and("paidAt").gte(d30)), PaymentTransaction.class)
                .forEach(p -> payments.merge(p.getCurrency(), p.getAmountMinor() - p.getRefundedMinor(), Long::sum));
        return new Overview(orgs, count("clinics", new Criteria()),
                count("platform_users", Criteria.where("userType").ne("PATIENT")), count("platform_users", Criteria.where("userType").is("PATIENT")),
                count("patients", new Criteria()), subsByStatus, byPlan, mrr, trialsEnding, payments,
                count("ai_suggestions", Criteria.where("createdAt").gte(d30)),
                count("background_jobs", Criteria.where("status").is(BackgroundJob.Status.DEAD)),
                count("followup_escalations", Criteria.where("level").is(FollowUpEscalation.Level.URGENT).and("status").is(FollowUpEscalation.Status.OPEN)),
                count("audit_logs", Criteria.where("action").is("PAYMENT_WEBHOOK_REJECTED").and("occurredAt").gte(now.minus(Duration.ofHours(24)))));
    }

    // ===================== organizations =====================

    public PageResult<OrgRow> organizations(String q, String status, int page, int size) {
        Criteria c = new Criteria();
        List<Criteria> and = new ArrayList<>();
        if (q != null && !q.isBlank()) and.add(Criteria.where("name").regex(Pattern.quote(q.trim()), "i"));
        if (status != null && !status.isBlank()) and.add(Criteria.where("status").is(status));
        if (!and.isEmpty()) c = new Criteria().andOperator(and.toArray(Criteria[]::new));
        Query query = new Query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).skip((long) page * size).limit(size);
        long total = mongo.count(new Query(c), Organization.class);
        List<Organization> list = mongo.find(query, Organization.class);
        Map<String, Subscription> subs = new HashMap<>();
        mongo.find(new Query(Criteria.where("_id").in(list.stream().map(Organization::getId).toList())), Subscription.class)
                .forEach(s -> subs.put(s.getOrganizationId(), s));
        List<OrgRow> rows = list.stream().map(o -> {
            var s = subs.get(o.getId());
            return new OrgRow(o.getId(), o.getName(), o.getCountryCode(), o.getType() == null ? null : o.getType().name(), o.getStatus().name(),
                    s == null ? null : s.getPlanCode(), s == null ? null : s.getStatus().name(), s == null ? null : s.getCurrentPeriodEnd(),
                    count("clinics", Criteria.where("organizationId").is(o.getId())),
                    count("clinic_memberships", Criteria.where("organizationId").is(o.getId()).and("status").is("ACTIVE")),
                    o.getCreatedAt());
        }).toList();
        return new PageResult<>(rows, page, size, total);
    }

    public OrgDetail organization(String id) {
        var o = requireOrg(id);
        var owner = mongo.findById(o.getOwnerUserId(), com.smartclinic.identity.domain.PlatformUser.class);
        var clinics = mongo.find(new Query(Criteria.where("organizationId").is(id)), com.smartclinic.tenancy.domain.Clinic.class).stream()
                .map(c -> new ClinicRow(c.getId(), c.getName(), c.getAddress() == null ? null : c.getAddress().getCity(), c.getSpecialtyCode(), c.getCreatedAt()))
                .toList();
        var invoices = mongo.find(new Query(Criteria.where("organizationId").is(id)).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(20), Invoice.class);
        List<Map<String, Object>> actions = new ArrayList<>();
        mongo.find(new Query(Criteria.where("organizationId").is(id).and("action").regex("^ADMIN_")).with(Sort.by(Sort.Direction.DESC, "occurredAt")).limit(30),
                Map.class, "audit_logs").forEach(m -> actions.add(Map.of(
                        "action", String.valueOf(m.get("action")), "at", String.valueOf(m.get("occurredAt")),
                        "details", m.get("details") == null ? Map.of() : m.get("details"))));
        return new OrgDetail(o, owner == null ? null : owner.getDisplayName(), owner == null ? null : owner.getEmail(),
                subscriptions.status(id) == null ? null : mongo.findById(id, Subscription.class), subscriptions.usage(id), clinics, invoices, actions);
    }

    public void setSuspended(String id, boolean suspend, String reason, String adminId) {
        String r = requireReason(reason);
        var o = requireOrg(id);
        if (suspend && o.getStatus() == OrganizationStatus.SUSPENDED || !suspend && o.getStatus() == OrganizationStatus.ACTIVE) return;
        mongo.updateFirst(new Query(Criteria.where("_id").is(id)),
                new Update().set("status", suspend ? OrganizationStatus.SUSPENDED : OrganizationStatus.ACTIVE), Organization.class);
        audit.recordScoped(adminId, id, null, suspend ? "ADMIN_ORG_SUSPENDED" : "ADMIN_ORG_REACTIVATED", "Organization", id, AuditOutcome.SUCCESS,
                Map.of("reason", r));
    }

    public Subscription extendTrial(String id, int days, String reason, String adminId) {
        requireOrg(id);
        return subscriptions.adminExtendTrial(id, days, adminId, requireReason(reason));
    }

    public Subscription grant(String id, String planCode, Instant until, String reason, String adminId) {
        requireOrg(id);
        return subscriptions.adminGrant(id, planCode, until, adminId, requireReason(reason));
    }

    // ===================== AI quality (SC-085) =====================

    public AiQuality aiQuality(int days) {
        int d = Math.max(1, Math.min(days, 90));
        Instant since = Instant.now().minus(Duration.ofDays(d));
        Query q = new Query(Criteria.where("createdAt").gte(since));
        q.fields().include("task", "routing", "status", "items.decision", "items.unsupported", "unknownRefs", "latencyMs", "error", "createdAt");
        Map<String, long[]> acc = new TreeMap<>();
        Map<String, Long> latency = new HashMap<>();
        List<Map<String, Object>> failures = new ArrayList<>();
        for (AiSuggestion s : mongo.find(q, AiSuggestion.class)) {
            String key = s.getTask() + "|" + s.getRouting();
            long[] a = acc.computeIfAbsent(key, k -> new long[9]);
            a[0]++;
            if (s.getStatus() == AiSuggestion.Status.FAILED) {
                a[1]++;
                if (failures.size() < 20) failures.add(Map.of("id", s.getId(), "task", s.getTask().name(), "routing", s.getRouting(),
                        "error", Objects.toString(s.getError(), "").replaceAll(":.*", ""), "at", s.getCreatedAt().toString()));
            }
            for (var it : s.getItems()) {
                a[6]++;
                if (it.isUnsupported()) a[5]++;
                if (it.getDecision() == AiSuggestion.Item.Decision.ACCEPTED) { a[2]++; a[3]++; }
                if (it.getDecision() == AiSuggestion.Item.Decision.REJECTED) { a[2]++; a[4]++; }
            }
            if (s.getUnknownRefs() != null && !s.getUnknownRefs().isEmpty()) a[7]++;
            latency.merge(key, s.getLatencyMs(), Long::sum);
        }
        List<AiRow> rows = acc.entrySet().stream().map(e -> {
            String[] k = e.getKey().split("\\|");
            long[] a = e.getValue();
            return new AiRow(k[0], k[1], a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[0] == 0 ? 0 : (double) latency.get(e.getKey()) / a[0]);
        }).toList();
        long bot = count("followup_messages", Criteria.where("kind").is(FollowUpMessage.Kind.BOT_ANSWER).and("createdAt").gte(since));
        long fwd = count("followup_messages", Criteria.where("kind").is(FollowUpMessage.Kind.SYSTEM).and("key").is("FOLLOWUP_FORWARDED").and("createdAt").gte(since));
        return new AiQuality(d, rows, bot, fwd, failures);
    }

    // ===================== background jobs =====================

    public JobsView jobs() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (BackgroundJob.Status s : BackgroundJob.Status.values()) byStatus.put(s.name(), count("background_jobs", Criteria.where("status").is(s)));
        var agg = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("status").in("PENDING", "RUNNING", "DEAD")),
                Aggregation.group("type", "status").count().as("count"));
        List<Map<String, Object>> byType = new ArrayList<>();
        mongo.aggregate(agg, "background_jobs", Map.class).getMappedResults().forEach(m -> {
            Object idObj = m.get("_id");
            Map<?, ?> id = idObj instanceof Map<?, ?> mm ? mm : m;
            byType.add(Map.of("type", String.valueOf(id.get("type")), "status", String.valueOf(id.get("status")), "count", m.get("count")));
        });
        var dead = mongo.find(new Query(Criteria.where("status").is(BackgroundJob.Status.DEAD)).with(Sort.by(Sort.Direction.DESC, "completedAt")).limit(50),
                BackgroundJob.class);
        var oldest = mongo.findOne(new Query(Criteria.where("status").is(BackgroundJob.Status.PENDING).and("runAt").lte(Instant.now()))
                .with(Sort.by("runAt")).limit(1), BackgroundJob.class);
        return new JobsView(byStatus, byType, dead, oldest == null ? null : oldest.getRunAt());
    }

    /** Runs a failed job again from scratch. Handlers are idempotent, so this is safe. */
    public void retryJob(String id, String adminId) {
        var r = mongo.updateFirst(new Query(Criteria.where("_id").is(id).and("status").is(BackgroundJob.Status.DEAD)),
                new Update().set("status", BackgroundJob.Status.PENDING).set("attempts", 0).set("runAt", Instant.now())
                        .unset("completedAt").unset("expireAt").unset("lastError"), BackgroundJob.class);
        if (r.getModifiedCount() == 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Only failed jobs can be retried.");
        audit.recordScoped(adminId, null, null, "ADMIN_JOB_RETRIED", "BackgroundJob", id, AuditOutcome.SUCCESS, Map.of());
    }

    public void dismissJob(String id, String reason, String adminId) {
        String r = requireReason(reason);
        var res = mongo.updateFirst(new Query(Criteria.where("_id").is(id).and("status").is(BackgroundJob.Status.DEAD)),
                new Update().set("status", BackgroundJob.Status.DISMISSED).set("expireAt", Instant.now().plus(Duration.ofDays(30))), BackgroundJob.class);
        if (res.getModifiedCount() == 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Only failed jobs can be dismissed.");
        audit.recordScoped(adminId, null, null, "ADMIN_JOB_DISMISSED", "BackgroundJob", id, AuditOutcome.SUCCESS, Map.of("reason", r));
    }

    // ===================== system =====================

    public SystemView system() {
        Map<String, Object> h = new LinkedHashMap<>();
        // Direct pings instead of the actuator health API (its classes moved in Spring Boot 4).
        String db = check(() -> mongo.executeCommand(new Document("ping", 1)));
        String cache = check(() -> redis.hasKey("smart-clinic:health-probe"));   // any round-trip proves Redis answers
        h.put("status", "UP".equals(db) && "UP".equals(cache) ? "UP" : "DOWN");
        h.put("mongo", db);
        h.put("redis", cache);
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("storage", props.storage() == null ? null : props.storage().type());
        cfg.put("malwareScanner", props.scanning() == null ? null : props.scanning().type());
        cfg.put("mailTransport", props.mail() == null ? null : props.mail().transport());
        cfg.put("aiProviders", aiProviders.stream().map(p -> p.location().name() + (p.modelName() == null ? "" : " (" + p.modelName() + ")")).toList());
        cfg.put("paymentProviders", List.of("PAYMOB", "STRIPE", "SANDBOX").stream().filter(c -> gateways.byCode(c).isPresent()).toList());
        cfg.put("ocr", props.extraction() != null && props.extraction().enabled());
        cfg.put("demoDrugData", props.medications() != null && props.medications().seedDemo());
        cfg.put("adminMfaRequired", props.platform() == null || props.platform().requireMfa());
        return new SystemView(h, cfg, mongo.findAll(MedicationDataset.class));
    }

    public List<Map<String, Object>> adminLog() {
        List<Map<String, Object>> out = new ArrayList<>();
        mongo.find(new Query(Criteria.where("action").regex("^ADMIN_")).with(Sort.by(Sort.Direction.DESC, "occurredAt")).limit(100), Map.class, "audit_logs")
                .forEach(m -> out.add(Map.of("action", String.valueOf(m.get("action")), "at", String.valueOf(m.get("occurredAt")),
                        "actorId", String.valueOf(m.get("actorId")), "organizationId", String.valueOf(m.get("organizationId")),
                        "details", m.get("details") == null ? Map.of() : m.get("details"))));
        return out;
    }

    // ===================== helpers =====================

    private long count(String collection, Criteria c) { return mongo.count(new Query(c), collection); }

    private Organization requireOrg(String id) {
        var o = mongo.findById(id, Organization.class);
        if (o == null) throw new BusinessException(ErrorCode.ORGANIZATION_NOT_FOUND, "Organization not found.");
        return o;
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.trim().length() < 5) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Give a reason (at least 5 characters). It's kept in the audit log.");
        if (reason.length() > 500) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Keep the reason under 500 characters.");
        return reason.trim();
    }

    private static String check(Runnable probe) {
        try { probe.run(); return "UP"; } catch (RuntimeException e) { return "DOWN"; }
    }
}
