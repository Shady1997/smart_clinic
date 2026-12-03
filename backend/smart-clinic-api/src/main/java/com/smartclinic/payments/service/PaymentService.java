package com.smartclinic.payments.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.payments.PaymentTransactionRepository;
import com.smartclinic.payments.domain.*;
import com.smartclinic.payments.gateway.PaymentGateway;
import com.smartclinic.payments.gateway.PaymentGateway.EventStatus;
import com.smartclinic.payments.gateway.SandboxGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Payments core (Epic 15). Rules:
 * - A payment becomes PAID only from a verified provider event or a server-side status query — never
 *   from the browser redirect.
 * - Every provider event is recorded once (provider|eventId unique); duplicates and replays are ignored.
 * - Amount and currency in the event must match what we asked for.
 * - State changes are atomic conditional updates, so concurrent webhooks can't double-apply.
 */
@Service
public class PaymentService {
    public record CreateRequest(String organizationId, String clinicId, String clinicName, String countryCode,
                                String payerUserId, String patientId, String patientName, String customerEmail, String customerPhone,
                                PaymentPurpose purpose, String referenceId, String description, long amountMinor,
                                String currency, int currencyDigits, String idempotencyKey) {}

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Set<PaymentStatus> OPEN = EnumSet.of(PaymentStatus.CREATED, PaymentStatus.PENDING);

    private final PaymentTransactionRepository payments;
    private final GatewayRegistry gateways;
    private final MongoTemplate mongo;
    private final JobQueue jobs;
    private final AuditService audit;
    private final NotificationService notifications;
    private final Map<PaymentPurpose, PaymentPurposeHandler> handlers;
    private final Duration checkoutExpiry;
    private final String webBase;

    public PaymentService(PaymentTransactionRepository payments, GatewayRegistry gateways, MongoTemplate mongo, JobQueue jobs,
                          AuditService audit, NotificationService notifications, List<PaymentPurposeHandler> handlers,
                          AppProperties props) {
        this.payments = payments;
        this.gateways = gateways;
        this.mongo = mongo;
        this.jobs = jobs;
        this.audit = audit;
        this.notifications = notifications;
        this.handlers = handlers.stream().collect(Collectors.toMap(PaymentPurposeHandler::purpose, Function.identity()));
        this.checkoutExpiry = props.payments().checkoutExpiry();
        this.webBase = props.web().baseUrl();
    }

    // ---------- create ----------

    public PaymentTransaction create(CreateRequest r) {
        if (r.amountMinor() <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Amount must be positive.");
        String key = r.idempotencyKey() == null || r.idempotencyKey().isBlank() ? null
                : Tokens.sha256(r.payerUserId() + "|" + r.idempotencyKey());
        if (key != null) {
            var existing = payments.findByIdempotencyKey(key);
            if (existing.isPresent()) return existing.get();
        }
        PaymentGateway gateway = gateways.select(r.countryCode(), r.currency());

        var p = new PaymentTransaction();
        p.setOrganizationId(r.organizationId());
        p.setClinicId(r.clinicId());
        p.setClinicName(r.clinicName());
        p.setPayerUserId(r.payerUserId());
        p.setPatientId(r.patientId());
        p.setPatientName(r.patientName());
        p.setPurpose(r.purpose());
        p.setReferenceId(r.referenceId());
        p.setDescription(r.description());
        p.setAmountMinor(r.amountMinor());
        p.setCurrency(r.currency());
        p.setCurrencyDigits(r.currencyDigits());
        p.setProvider(gateway.code());
        p.setIdempotencyKey(key);
        p.setExpiresAt(Instant.now().plus(checkoutExpiry));
        try {
            p = payments.insert(p);
        } catch (DuplicateKeyException e) {
            return payments.findByIdempotencyKey(key).orElseThrow();
        }

        try {
            var checkout = gateway.createCheckout(new PaymentGateway.CheckoutRequest(
                    p.getId(), p.getAmountMinor(), p.getCurrency(), p.getCurrencyDigits(), p.getDescription(),
                    r.customerEmail(), r.patientName(), r.customerPhone(),
                    webBase + "/payments/return?paymentId=" + p.getId(),
                    webBase + "/api/v1/payments/webhooks/" + gateway.code().toLowerCase(),
                    checkoutExpiry.toSeconds()));
            p.setProviderReference(checkout.providerReference());
            p.setCheckoutUrl(checkout.redirectUrl());
            p.setStatus(PaymentStatus.PENDING);
            p = payments.save(p);
        } catch (PaymentGateway.ProviderException e) {
            log.warn("Checkout creation failed at {}: {}", gateway.code(), e.getMessage());
            markFailed(p, "PROVIDER_UNAVAILABLE");
            throw new BusinessException(ErrorCode.PAYMENT_PROVIDER_ERROR, "The payment provider isn't responding. Please try again shortly.");
        }
        jobs.enqueueAt(PaymentExpiryJob.TYPE, p.getOrganizationId(), p.getClinicId(), Map.of("paymentId", p.getId()), p.getExpiresAt());
        audit.recordScoped(r.payerUserId(), p.getOrganizationId(), p.getClinicId(), "PAYMENT_CREATED", "PaymentTransaction", p.getId(),
                AuditOutcome.SUCCESS, Map.of("provider", p.getProvider(), "purpose", p.getPurpose().name(),
                        "amountMinor", p.getAmountMinor(), "currency", p.getCurrency()));
        return p;
    }

    // ---------- webhooks ----------

    /** @return a short outcome code for logs/tests (the HTTP response is 200 unless the signature is invalid). */
    public String handleWebhook(String providerCode, Map<String, String> headers, Map<String, String> query, String body) {
        PaymentGateway gateway = gateways.byCode(providerCode)
                .orElseThrow(() -> new BusinessException(ErrorCode.WEBHOOK_INVALID, "Unknown payment provider."));
        PaymentGateway.WebhookEvent ev;
        try {
            ev = gateway.verifyWebhook(headers, query, body == null ? "" : body);
        } catch (PaymentGateway.InvalidWebhookException e) {
            audit.recordScoped(null, null, null, "PAYMENT_WEBHOOK_REJECTED", "PaymentWebhook", null, AuditOutcome.DENIED,
                    Map.of("provider", gateway.code(), "reason", e.getMessage()));
            throw new BusinessException(ErrorCode.WEBHOOK_INVALID, "Invalid webhook signature.");
        }
        return apply(gateway.code(), ev, body);
    }

    String apply(String provider, PaymentGateway.WebhookEvent ev, String body) {
        if (ev.status() == EventStatus.IGNORED || ev.providerReference() == null) return "IGNORED";
        var record = new PaymentWebhookEvent();
        record.setEventKey(provider + "|" + ev.eventId());
        record.setProvider(provider);
        record.setEventType(ev.eventType());
        record.setProviderReference(ev.providerReference());
        record.setBodySha256(body == null ? null : Tokens.sha256(body));
        record.setReceivedAt(Instant.now());
        record.setExpireAt(Instant.now().plus(Duration.ofDays(400)));
        try {
            record = mongo.insert(record);
        } catch (DuplicateKeyException e) {
            return "DUPLICATE";
        }

        var payment = payments.findByProviderAndProviderReference(provider, ev.providerReference()).orElse(null);
        String outcome;
        if (payment == null) {
            outcome = "UNKNOWN_REFERENCE";
        } else if (ev.paymentIdHint() != null && !ev.paymentIdHint().isBlank() && !ev.paymentIdHint().equals(payment.getId())) {
            outcome = "REFERENCE_MISMATCH";
        } else {
            outcome = transition(payment, ev);
        }
        mongo.updateFirst(new Query(Criteria.where("_id").is(record.getId())),
                new Update().set("outcome", outcome).set("paymentId", payment == null ? null : payment.getId()), PaymentWebhookEvent.class);
        if (!outcome.equals("APPLIED") && !outcome.equals("NO_CHANGE")) {
            log.warn("Payment webhook {} {} → {}", provider, ev.eventType(), outcome);
        }
        return outcome;
    }

    private String transition(PaymentTransaction p, PaymentGateway.WebhookEvent ev) {
        switch (ev.status()) {
            case PAID -> {
                if (ev.amountMinor() != null && ev.amountMinor() != p.getAmountMinor() && !acceptableRounding(p, ev.amountMinor())
                        || ev.currency() != null && !ev.currency().isBlank() && !ev.currency().equalsIgnoreCase(p.getCurrency())) {
                    audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "PAYMENT_AMOUNT_MISMATCH", "PaymentTransaction",
                            p.getId(), AuditOutcome.DENIED, Map.of("expected", p.getAmountMinor(), "received", String.valueOf(ev.amountMinor())));
                    return "AMOUNT_MISMATCH";
                }
                boolean wasExpired = p.getStatus() == PaymentStatus.EXPIRED || p.getStatus() == PaymentStatus.FAILED;
                var updated = mongo.findAndModify(
                        new Query(Criteria.where("_id").is(p.getId()).and("status").in(PaymentStatus.CREATED, PaymentStatus.PENDING,
                                PaymentStatus.EXPIRED, PaymentStatus.FAILED)),
                        new Update().set("status", PaymentStatus.PAID).set("paidAt", Instant.now())
                                .set("providerTransactionId", ev.providerTransactionId()),
                        FindAndModifyOptions.options().returnNew(true), PaymentTransaction.class);
                if (updated == null) return "NO_CHANGE";
                audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "PAYMENT_PAID", "PaymentTransaction", p.getId(),
                        AuditOutcome.SUCCESS, Map.of("provider", p.getProvider(), "late", wasExpired));
                handler(updated).ifPresent(h -> h.onPaid(updated, wasExpired));
                return "APPLIED";
            }
            case FAILED -> {
                return markFailed(p, "DECLINED") ? "APPLIED" : "NO_CHANGE";
            }
            case EXPIRED -> {
                return markExpired(p) ? "APPLIED" : "NO_CHANGE";
            }
            case REFUNDED -> {
                var updated = mongo.findAndModify(
                        new Query(Criteria.where("_id").is(p.getId()).and("status").in(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED)),
                        new Update().set("status", PaymentStatus.REFUNDED).set("refundedMinor", p.getAmountMinor()).set("refundedAt", Instant.now()),
                        FindAndModifyOptions.options().returnNew(true), PaymentTransaction.class);
                if (updated == null) return "NO_CHANGE";
                handler(updated).ifPresent(h -> h.onRefunded(updated));
                return "APPLIED";
            }
            default -> {
                return "NO_CHANGE";
            }
        }
    }

    /** Stripe rounds 3-decimal currencies down to a multiple of 10. */
    private static boolean acceptableRounding(PaymentTransaction p, long received) {
        return p.getCurrencyDigits() == 3 && received == (p.getAmountMinor() / 10) * 10;
    }

    boolean markFailed(PaymentTransaction p, String reason) {
        var updated = mongo.findAndModify(new Query(Criteria.where("_id").is(p.getId()).and("status").in(OPEN)),
                new Update().set("status", PaymentStatus.FAILED).set("failedAt", Instant.now()).set("failureReason", reason),
                FindAndModifyOptions.options().returnNew(true), PaymentTransaction.class);
        if (updated == null) return false;
        audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "PAYMENT_FAILED", "PaymentTransaction", p.getId(),
                AuditOutcome.FAILURE, Map.of("reason", reason));
        handler(updated).ifPresent(h -> h.onFailed(updated));
        return true;
    }

    boolean markExpired(PaymentTransaction p) {
        var updated = mongo.findAndModify(new Query(Criteria.where("_id").is(p.getId()).and("status").in(OPEN)),
                new Update().set("status", PaymentStatus.EXPIRED).set("failedAt", Instant.now()).set("failureReason", "EXPIRED"),
                FindAndModifyOptions.options().returnNew(true), PaymentTransaction.class);
        if (updated == null) return false;
        audit.recordScoped(null, p.getOrganizationId(), p.getClinicId(), "PAYMENT_EXPIRED", "PaymentTransaction", p.getId(),
                AuditOutcome.FAILURE, Map.of());
        handler(updated).ifPresent(h -> h.onExpired(updated));
        return true;
    }

    /** Called by the expiry job: ask the provider once more (missed webhook), otherwise expire. */
    public void expireIfUnpaid(String paymentId) {
        var p = payments.findById(paymentId).orElse(null);
        if (p == null || !OPEN.contains(p.getStatus())) return;
        if (reconcileWithProvider(p)) return;
        markExpired(p);
    }

    /** Server-side status check, e.g. when the patient returns from checkout. Never trusts the redirect itself. */
    public PaymentTransaction reconcileForPayer(String userId, String paymentId) {
        var p = payments.findByIdAndPayerUserId(paymentId, userId).orElseThrow(PaymentService::notFound);
        if (OPEN.contains(p.getStatus())) reconcileWithProvider(p);
        return payments.findById(paymentId).orElseThrow();
    }

    private boolean reconcileWithProvider(PaymentTransaction p) {
        if (p.getProviderReference() == null) return false;
        var gateway = gateways.byCode(p.getProvider()).orElse(null);
        if (gateway == null) return false;
        var ev = gateway.fetchStatus(p.getProviderReference());
        if (ev.isEmpty() || ev.get().status() != EventStatus.PAID) return false;
        return "APPLIED".equals(apply(p.getProvider(), ev.get(), null));
    }

    // ---------- refunds ----------

    public PaymentTransaction refund(String actorId, PaymentTransaction p, Long amountMinor, String reason) {
        if (p.getStatus() != PaymentStatus.PAID && p.getStatus() != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new BusinessException(ErrorCode.PAYMENT_STATE, "Only paid payments can be refunded.");
        }
        long remaining = p.getAmountMinor() - p.getRefundedMinor();
        long amount = amountMinor == null ? remaining : amountMinor;
        if (amount <= 0 || amount > remaining) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Refund amount must be between 1 and the remaining paid amount.");
        }
        var gateway = gateways.byCode(p.getProvider())
                .orElseThrow(() -> new BusinessException(ErrorCode.NO_PAYMENT_PROVIDER, "This payment's provider is no longer configured."));
        var result = gateway.refund(p.getProviderTransactionId(), p.getProviderReference(), amount, p.getCurrency());
        if (!result.success()) {
            audit.recordScoped(actorId, p.getOrganizationId(), p.getClinicId(), "PAYMENT_REFUND", "PaymentTransaction", p.getId(),
                    AuditOutcome.FAILURE, Map.of("error", String.valueOf(result.error())));
            throw new BusinessException(ErrorCode.PAYMENT_PROVIDER_ERROR, "The refund couldn't be processed by the payment provider.");
        }
        long refunded = p.getRefundedMinor() + amount;
        PaymentStatus status = refunded >= p.getAmountMinor() ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED;
        var updated = mongo.findAndModify(new Query(Criteria.where("_id").is(p.getId()).and("refundedMinor").is(p.getRefundedMinor())),
                new Update().set("refundedMinor", refunded).set("status", status).set("refundedAt", Instant.now())
                        .set("refundReason", reason == null ? null : reason.trim()),
                FindAndModifyOptions.options().returnNew(true), PaymentTransaction.class);
        if (updated == null) throw new BusinessException(ErrorCode.PAYMENT_STATE, "This payment changed meanwhile. Reload and try again.");
        audit.recordScoped(actorId, p.getOrganizationId(), p.getClinicId(), "PAYMENT_REFUNDED", "PaymentTransaction", p.getId(),
                AuditOutcome.SUCCESS, Map.of("amountMinor", amount, "refundId", String.valueOf(result.providerRefundId())));
        handler(updated).ifPresent(h -> h.onRefunded(updated));
        notifications.notify(updated.getPayerUserId(), NotificationType.PAYMENT_REFUNDED, null, null,
                Map.of("amount", String.valueOf(amount), "currency", updated.getCurrency(), "digits", String.valueOf(updated.getCurrencyDigits()),
                        "clinic", Objects.toString(updated.getClinicName(), "")), "/me");
        return updated;
    }

    public PaymentTransaction refundByStaff(TenantContext ctx, String id, Long amountMinor, String reason) {
        return refund(ctx.userId(), payments.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(PaymentService::notFound), amountMinor, reason);
    }

    // ---------- queries ----------

    public PageResult<PaymentTransaction> forClinic(TenantContext ctx, int page, int size) {
        var p = payments.findByClinicIdOrderByCreatedAtDesc(ctx.clinicId(), PageRequest.of(page, size));
        return new PageResult<>(p.getContent(), page, size, p.getTotalElements());
    }

    public PaymentTransaction forClinic(TenantContext ctx, String id) {
        return payments.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(PaymentService::notFound);
    }

    public List<PaymentTransaction> forPayer(String userId) {
        return payments.findByPayerUserIdOrderByCreatedAtDesc(userId);
    }

    public PaymentTransaction forPayer(String userId, String id) {
        return payments.findByIdAndPayerUserId(id, userId).orElseThrow(PaymentService::notFound);
    }

    public Optional<PaymentTransaction> latestFor(PaymentPurpose purpose, String referenceId) {
        return payments.findByPurposeAndReferenceIdOrderByCreatedAtDesc(purpose, referenceId).stream().findFirst();
    }

    // ---------- sandbox ----------

    /** The sandbox checkout page: the payer simulates success or failure; a signed event goes through the normal path. */
    public PaymentTransaction completeSandbox(String userId, String paymentId, boolean success, SandboxGateway sandbox) {
        var p = payments.findByIdAndPayerUserId(paymentId, userId).orElseThrow(PaymentService::notFound);
        if (!SandboxGateway.CODE.equals(p.getProvider())) throw new BusinessException(ErrorCode.PAYMENT_STATE, "Not a sandbox payment.");
        String[] signed = sandbox.signedEvent(p.getProviderReference(), p.getId(), success ? "PAID" : "FAILED", p.getAmountMinor(), p.getCurrency());
        handleWebhook(SandboxGateway.CODE, Map.of(SandboxGateway.SIGNATURE_HEADER, signed[1]), Map.of(), signed[0]);
        return payments.findById(paymentId).orElseThrow();
    }

    private Optional<PaymentPurposeHandler> handler(PaymentTransaction p) {
        return Optional.ofNullable(handlers.get(p.getPurpose()));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.PAYMENT_NOT_FOUND, "Payment not found.");
    }
}
