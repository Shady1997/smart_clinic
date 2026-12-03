package com.smartclinic.billing;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.service.ClinicSequenceService;
import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.service.PaymentService;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import com.smartclinic.identity.repo.PlatformUserRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.*;

/** SC-144–SC-150: trial, subscribe, change plan (prorated), renew, cancel, lapse; SC-153 invoices. */
@Service
public class SubscriptionService {
    public record Usage(long clinics, long doctors, long staff, long aiRequests) {}
    public record Overview(Subscription subscription, PlanCatalog.Plan plan, Usage usage, List<Invoice> invoices) {}
    public record Quote(String planCode, PlanCatalog.Cycle cycle, Invoice.Kind kind, String currency, long priceMinor, long creditMinor,
                        long subtotalMinor, long vatMinor, long totalMinor, boolean scheduled, Instant effectiveAt) {}
    public record CheckoutResult(Quote quote, String invoiceId, String paymentId, String checkoutUrl) {}
    public record StatusView(String planCode, Subscription.Status status, Instant trialEndsAt, Instant currentPeriodEnd, Instant graceUntil,
                             boolean cancelAtPeriodEnd) {}

    static final Duration GRACE = Duration.ofDays(7);
    static final Duration REMIND_BEFORE = Duration.ofDays(7);

    private final SubscriptionRepository subscriptions;
    private final InvoiceRepository invoices;
    private final PlanCatalog catalog;
    private final OrganizationRepository orgs;
    private final ClinicRepository clinics;
    private final ClinicMembershipRepository members;
    private final PlatformUserRepository users;
    private final ClinicSequenceService sequences;
    private final ObjectProvider<PaymentService> payments;
    private final ObjectProvider<Entitlements> entitlements;
    private final JobQueue jobs;
    private final NotificationService notifications;
    private final AuditService audit;

    public SubscriptionService(SubscriptionRepository subscriptions, InvoiceRepository invoices, PlanCatalog catalog, OrganizationRepository orgs,
                               ClinicRepository clinics, ClinicMembershipRepository members, PlatformUserRepository users,
                               ClinicSequenceService sequences, ObjectProvider<PaymentService> payments, ObjectProvider<Entitlements> entitlements,
                               JobQueue jobs, NotificationService notifications, AuditService audit) {
        this.subscriptions = subscriptions;
        this.invoices = invoices;
        this.catalog = catalog;
        this.orgs = orgs;
        this.clinics = clinics;
        this.members = members;
        this.users = users;
        this.sequences = sequences;
        this.payments = payments;
        this.entitlements = entitlements;
        this.jobs = jobs;
        this.notifications = notifications;
        this.audit = audit;
    }

    // ===================== trial =====================

    public Subscription startTrial(String orgId) {
        var existing = subscriptions.findById(orgId);
        if (existing.isPresent()) return existing.get();
        var org = orgs.findById(orgId).orElseThrow();
        var trial = catalog.require(PlanCatalog.TRIAL);
        Instant now = Instant.now();
        var s = new Subscription();
        s.setOrganizationId(orgId);
        s.setPlanCode(PlanCatalog.TRIAL);
        s.setStatus(Subscription.Status.TRIALING);
        s.setCurrency(Objects.toString(org.getDefaultCurrency(), "USD"));
        s.setTrialEndsAt(now.plus(Duration.ofDays(trial.trialDays() == null ? 14 : trial.trialDays())));
        s.setCurrentPeriodStart(now);
        s.setCurrentPeriodEnd(s.getTrialEndsAt());
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        try {
            s = subscriptions.insert(s);
        } catch (DuplicateKeyException e) {
            return subscriptions.findById(orgId).orElseThrow();
        }
        schedulePeriodJobs(s);
        audit.recordScoped(null, orgId, null, "SUBSCRIPTION_TRIAL_STARTED", "Subscription", orgId, AuditOutcome.SUCCESS,
                Map.of("trialEndsAt", s.getTrialEndsAt().toString()));
        return s;
    }

    // ===================== read =====================

    public Overview overview(TenantContext ctx) {
        var s = entitlements.getObject().subscription(ctx.organizationId());
        var plan = catalog.find(s.getPlanCode()).orElse(null);
        return new Overview(s, plan, usage(ctx.organizationId()),
                invoices.findTop50ByOrganizationIdAndStatusNotOrderByCreatedAtDesc(ctx.organizationId(), Invoice.Status.VOID));
    }

    public StatusView status(String orgId) {
        var s = entitlements.getObject().subscription(orgId);
        return new StatusView(s.getPlanCode(), s.getStatus(), s.getTrialEndsAt(), s.getCurrentPeriodEnd(), s.getGraceUntil(), s.isCancelAtPeriodEnd());
    }

    public Usage usage(String orgId) {
        long clinicCount = clinics.findByOrganizationId(orgId).size();
        var active = members.findByOrganizationIdAndStatus(orgId, MembershipStatus.ACTIVE);
        Set<String> doctors = new HashSet<>(), staff = new HashSet<>();
        active.forEach(m -> (m.getRoles().contains("DOCTOR") ? doctors : staff).add(m.getUserId()));
        staff.removeAll(doctors);
        return new Usage(clinicCount, doctors.size(), staff.size(), entitlements.getObject().aiUsedThisMonth(orgId));
    }

    public List<PlanCatalog.Plan> plans() { return catalog.selectable(); }

    // ===================== quote & checkout =====================

    public Quote quote(TenantContext ctx, String planCode, PlanCatalog.Cycle cycle) {
        var org = orgs.findById(ctx.organizationId()).orElseThrow();
        var s = entitlements.getObject().subscription(ctx.organizationId());
        var target = catalog.find(planCode).filter(PlanCatalog.Plan::selectable)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose an available plan."));
        String currency = catalog.currencyFor(target, Objects.toString(org.getDefaultCurrency(), "USD"));
        long price = target.price(currency, cycle).orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "This plan isn't sold with that billing cycle."));
        Instant now = Instant.now();
        var usage = usage(ctx.organizationId());
        boolean fitsUsage = usage.clinics() <= target.limits().clinics() && usage.doctors() <= target.limits().doctors() && usage.staff() <= target.limits().staff();
        if (!fitsUsage) {
            throw new BusinessException(ErrorCode.PLAN_LIMIT_REACHED, "Your organization uses more clinics, doctors or staff than this plan allows. Remove some first.",
                    Map.of("usage", usage));
        }

        boolean active = s.getStatus() == Subscription.Status.ACTIVE;
        boolean samePlan = active && target.code().equals(s.getPlanCode()) && cycle == s.getCycle();
        long currentPrice = active ? catalog.find(s.getPlanCode()).flatMap(p -> p.price(s.getCurrency(), s.getCycle())).orElse(0L) : 0;
        boolean cheaperPerMonth = active && monthly(price, cycle) < monthly(currentPrice, s.getCycle()) && currency.equals(s.getCurrency());

        Invoice.Kind kind;
        long credit = 0;
        boolean scheduled = false;
        Instant effective;
        if (samePlan) {
            kind = Invoice.Kind.RENEWAL;
            effective = s.getCurrentPeriodEnd();
        } else if (cheaperPerMonth) {
            // Downgrades take effect at the next renewal; nothing to pay now.
            kind = Invoice.Kind.RENEWAL;
            scheduled = true;
            effective = s.getCurrentPeriodEnd();
        } else {
            kind = active ? Invoice.Kind.CHANGE : Invoice.Kind.NEW;
            if (active && currency.equals(s.getCurrency())) credit = Proration.credit(currentPrice, s.getCurrentPeriodStart(), s.getCurrentPeriodEnd(), now);
            effective = now;
        }
        long subtotal = scheduled ? 0 : Math.max(0, price - credit);
        long vat = Proration.vat(subtotal, catalog.vatRate(org.getCountryCode()));
        return new Quote(target.code(), cycle, kind, currency, price, credit, subtotal, vat, subtotal + vat, scheduled, effective);
    }

    public CheckoutResult checkout(TenantContext ctx, String planCode, PlanCatalog.Cycle cycle, String idempotencyKey) {
        var q = quote(ctx, planCode, cycle);
        var org = orgs.findById(ctx.organizationId()).orElseThrow();
        if (q.scheduled()) {
            var s = entitlements.getObject().subscription(ctx.organizationId());
            s.setScheduledPlanCode(q.planCode());
            s.setScheduledCycle(q.cycle());
            s.setUpdatedAt(Instant.now());
            subscriptions.save(s);
            audit.record("SUBSCRIPTION_CHANGE_SCHEDULED", "Subscription", ctx.organizationId(), AuditOutcome.SUCCESS,
                    Map.of("plan", q.planCode(), "cycle", q.cycle().name()));
            return new CheckoutResult(q, null, null, null);
        }
        if (q.totalMinor() <= 0) {
            // Fully covered by credit: apply without payment.
            var inv = invoice(ctx, org, q);
            inv.setStatus(Invoice.Status.PAID);
            inv.setPaidAt(Instant.now());
            inv.setNumber(nextNumber());
            invoices.save(inv);
            apply(inv);
            return new CheckoutResult(q, inv.getId(), null, null);
        }
        var inv = invoices.save(invoice(ctx, org, q));
        var user = users.findById(ctx.userId()).orElseThrow();
        var payment = payments.getObject().create(new PaymentService.CreateRequest(
                ctx.organizationId(), null, org.getName(), org.getCountryCode(), ctx.userId(), null, user.getDisplayName(),
                user.getEmail(), user.getPhone(), PaymentPurpose.SUBSCRIPTION, inv.getId(),
                "Smart Clinic " + q.planCode() + " (" + q.cycle().name().toLowerCase() + ")", q.totalMinor(), q.currency(),
                java.util.Currency.getInstance(q.currency()).getDefaultFractionDigits(), idempotencyKey));
        inv.setPaymentId(payment.getId());
        invoices.save(inv);
        audit.record("SUBSCRIPTION_CHECKOUT", "Invoice", inv.getId(), AuditOutcome.SUCCESS,
                Map.of("plan", q.planCode(), "kind", q.kind().name(), "totalMinor", q.totalMinor(), "currency", q.currency()));
        return new CheckoutResult(q, inv.getId(), payment.getId(), payment.getCheckoutUrl());
    }

    private Invoice invoice(TenantContext ctx, com.smartclinic.tenancy.domain.Organization org, Quote q) {
        var plan = catalog.require(q.planCode());
        var inv = new Invoice();
        inv.setOrganizationId(ctx.organizationId());
        inv.setOrganizationName(org.getName());
        inv.setCountryCode(org.getCountryCode());
        inv.setKind(q.kind());
        inv.setPlanCode(q.planCode());
        inv.setCycle(q.cycle());
        inv.setCurrency(q.currency());
        inv.setCurrencyDigits(java.util.Currency.getInstance(q.currency()).getDefaultFractionDigits());
        var line = new Invoice.Line();
        line.setDescription(plan.name().en() + " — " + (q.cycle() == PlanCatalog.Cycle.YEARLY ? "1 year" : "1 month"));
        line.setAmountMinor(q.priceMinor());
        inv.getLines().add(line);
        if (q.creditMinor() > 0) {
            var c = new Invoice.Line();
            c.setDescription("Credit for unused time on the previous plan");
            c.setAmountMinor(-q.creditMinor());
            inv.getLines().add(c);
        }
        inv.setSubtotalMinor(q.subtotalMinor());
        inv.setVatRate(catalog.vatRate(org.getCountryCode()));
        inv.setVatMinor(q.vatMinor());
        inv.setTotalMinor(q.totalMinor());
        inv.setCreatedBy(ctx.userId());
        inv.setCreatedAt(Instant.now());
        return inv;
    }

    // ===================== payment outcomes =====================

    /** Verified payment for an invoice → apply the period. Idempotent per invoice. */
    void invoicePaid(String invoiceId) {
        var inv = invoices.findById(invoiceId).orElse(null);
        if (inv == null || inv.getStatus() == Invoice.Status.PAID) return;
        inv.setStatus(Invoice.Status.PAID);
        inv.setPaidAt(Instant.now());
        inv.setNumber(nextNumber());
        invoices.save(inv);
        apply(inv);
    }

    void invoiceVoid(String invoiceId) {
        invoices.findById(invoiceId).filter(i -> i.getStatus() == Invoice.Status.OPEN).ifPresent(i -> {
            i.setStatus(Invoice.Status.VOID);
            invoices.save(i);
        });
    }

    private void apply(Invoice inv) {
        var s = entitlements.getObject().subscription(inv.getOrganizationId());
        Instant now = Instant.now();
        Instant start;
        if (inv.getKind() == Invoice.Kind.RENEWAL && s.getStatus() == Subscription.Status.ACTIVE && s.getCurrentPeriodEnd().isAfter(now)) {
            start = s.getCurrentPeriodEnd(); // renewing early: continue after the current period
        } else {
            start = now;
        }
        s.setPlanCode(inv.getPlanCode());
        s.setCycle(inv.getCycle());
        s.setCurrency(inv.getCurrency());
        // Early renewal (start in the future) keeps the current start and appends the paid period.
        if (!start.isAfter(now)) s.setCurrentPeriodStart(start);
        s.setCurrentPeriodEnd(Proration.addCycle(start, inv.getCycle()));
        s.setStatus(Subscription.Status.ACTIVE);
        s.setGraceUntil(null);
        s.setCancelAtPeriodEnd(false);
        s.setComplimentary(false);
        if (inv.getPlanCode().equals(s.getScheduledPlanCode())) {
            s.setScheduledPlanCode(null);
            s.setScheduledCycle(null);
        }
        s.setUpdatedAt(now);
        s = subscriptions.save(s);
        inv.setPeriodStart(start);
        inv.setPeriodEnd(s.getCurrentPeriodEnd());
        invoices.save(inv);
        schedulePeriodJobs(s);
        notifyOwner(s.getOrganizationId(), NotificationType.SUBSCRIPTION_ACTIVATED, Map.of("plan", s.getPlanCode()));
        audit.recordScoped(null, s.getOrganizationId(), null, "SUBSCRIPTION_ACTIVATED", "Subscription", s.getOrganizationId(), AuditOutcome.SUCCESS,
                Map.of("plan", s.getPlanCode(), "periodEnd", s.getCurrentPeriodEnd().toString(), "invoice", Objects.toString(inv.getNumber(), "")));
    }

    // ===================== cancel / resume =====================

    public Subscription setCancelAtPeriodEnd(TenantContext ctx, boolean cancel) {
        var s = entitlements.getObject().subscription(ctx.organizationId());
        if (s.getStatus() != Subscription.Status.ACTIVE) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Only an active paid subscription can be cancelled or resumed.");
        s.setCancelAtPeriodEnd(cancel);
        s.setUpdatedAt(Instant.now());
        s = subscriptions.save(s);
        audit.record(cancel ? "SUBSCRIPTION_CANCEL_SCHEDULED" : "SUBSCRIPTION_RESUMED", "Subscription", ctx.organizationId(), AuditOutcome.SUCCESS, Map.of());
        return s;
    }

    public Invoice invoice(TenantContext ctx, String id) {
        return invoices.findByIdAndOrganizationId(id, ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVOICE_NOT_FOUND, "Invoice not found."));
    }

    // ===================== platform administration =====================

    /** Extends (or restarts) a trial by N days from the later of now and the current end. */
    public Subscription adminExtendTrial(String orgId, int days, String adminId, String reason) {
        if (days < 1 || days > 90) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Extend by 1–90 days.");
        var s = entitlements.getObject().subscription(orgId);
        if (s.getStatus() == Subscription.Status.ACTIVE) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This organization already has a paid plan.");
        Instant from = s.getCurrentPeriodEnd() != null && s.getCurrentPeriodEnd().isAfter(Instant.now()) ? s.getCurrentPeriodEnd() : Instant.now();
        s.setPlanCode(PlanCatalog.TRIAL);
        s.setStatus(Subscription.Status.TRIALING);
        s.setTrialEndsAt(from.plus(Duration.ofDays(days)));
        s.setCurrentPeriodEnd(s.getTrialEndsAt());
        s.setGraceUntil(null);
        s.setAdminNote(reason);
        s.setUpdatedAt(Instant.now());
        s = subscriptions.save(s);
        schedulePeriodJobs(s);
        audit.recordScoped(adminId, orgId, null, "ADMIN_TRIAL_EXTENDED", "Subscription", orgId, AuditOutcome.SUCCESS,
                Map.of("days", days, "reason", reason, "trialEndsAt", s.getTrialEndsAt().toString()));
        return s;
    }

    /** Activates a plan without payment until a date (partners, pilots, goodwill). */
    public Subscription adminGrant(String orgId, String planCode, Instant until, String adminId, String reason) {
        var plan = catalog.find(planCode).filter(PlanCatalog.Plan::selectable)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose an available plan."));
        if (until == null || !until.isAfter(Instant.now().plus(Duration.ofDays(1))) || until.isAfter(Instant.now().plus(Duration.ofDays(730)))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose an end date between tomorrow and two years from now.");
        }
        var s = entitlements.getObject().subscription(orgId);
        s.setPlanCode(plan.code());
        s.setStatus(Subscription.Status.ACTIVE);
        s.setCycle(PlanCatalog.Cycle.MONTHLY);
        s.setCurrentPeriodStart(Instant.now());
        s.setCurrentPeriodEnd(until);
        s.setGraceUntil(null);
        s.setCancelAtPeriodEnd(false);
        s.setComplimentary(true);
        s.setAdminNote(reason);
        s.setUpdatedAt(Instant.now());
        s = subscriptions.save(s);
        schedulePeriodJobs(s);
        audit.recordScoped(adminId, orgId, null, "ADMIN_PLAN_GRANTED", "Subscription", orgId, AuditOutcome.SUCCESS,
                Map.of("plan", plan.code(), "until", until.toString(), "reason", reason));
        return s;
    }

    // ===================== scheduled lifecycle =====================

    private void schedulePeriodJobs(Subscription s) {
        Map<String, String> payload = Map.of("organizationId", s.getOrganizationId(), "periodEnd", String.valueOf(s.getCurrentPeriodEnd().getEpochSecond()));
        Instant remind = s.getCurrentPeriodEnd().minus(REMIND_BEFORE);
        if (remind.isAfter(Instant.now())) jobs.enqueueAt(SubscriptionJobs.REMIND, s.getOrganizationId(), null, payload, remind);
        jobs.enqueueAt(SubscriptionJobs.PERIOD_END, s.getOrganizationId(), null, payload, s.getCurrentPeriodEnd());
    }

    void remind(String orgId, long periodEnd) {
        var s = subscriptions.findById(orgId).orElse(null);
        if (s == null || s.getCurrentPeriodEnd().getEpochSecond() != periodEnd || s.isCancelAtPeriodEnd()) return;
        if (s.getStatus() != Subscription.Status.ACTIVE && s.getStatus() != Subscription.Status.TRIALING) return;
        notifyOwner(orgId, NotificationType.SUBSCRIPTION_RENEWAL_DUE, Map.of("date", s.getCurrentPeriodEnd().toString()));
    }

    /** Period over and not renewed: cancelled → expired; otherwise past due with a grace period. */
    void periodEnded(String orgId, long periodEnd) {
        var s = subscriptions.findById(orgId).orElse(null);
        if (s == null || s.getCurrentPeriodEnd().getEpochSecond() != periodEnd) return;
        if (s.getStatus() != Subscription.Status.ACTIVE && s.getStatus() != Subscription.Status.TRIALING) return;
        if (s.isCancelAtPeriodEnd()) {
            expire(s);
            return;
        }
        s.setStatus(Subscription.Status.PAST_DUE);
        s.setGraceUntil(Instant.now().plus(GRACE));
        s.setUpdatedAt(Instant.now());
        s = subscriptions.save(s);
        jobs.enqueueAt(SubscriptionJobs.GRACE_END, orgId, null, Map.of("organizationId", orgId, "graceUntil", String.valueOf(s.getGraceUntil().getEpochSecond())), s.getGraceUntil());
        notifyOwner(orgId, NotificationType.SUBSCRIPTION_PAST_DUE, Map.of("date", s.getGraceUntil().toString()));
        audit.recordScoped(null, orgId, null, "SUBSCRIPTION_PAST_DUE", "Subscription", orgId, AuditOutcome.SUCCESS, Map.of());
    }

    void graceEnded(String orgId, long graceUntil) {
        var s = subscriptions.findById(orgId).orElse(null);
        if (s == null || s.getStatus() != Subscription.Status.PAST_DUE || s.getGraceUntil() == null || s.getGraceUntil().getEpochSecond() != graceUntil) return;
        expire(s);
    }

    private void expire(Subscription s) {
        s.setStatus(Subscription.Status.EXPIRED);
        s.setUpdatedAt(Instant.now());
        subscriptions.save(s);
        notifyOwner(s.getOrganizationId(), NotificationType.SUBSCRIPTION_EXPIRED, Map.of());
        audit.recordScoped(null, s.getOrganizationId(), null, "SUBSCRIPTION_EXPIRED", "Subscription", s.getOrganizationId(), AuditOutcome.SUCCESS, Map.of());
    }

    private void notifyOwner(String orgId, NotificationType type, Map<String, String> params) {
        orgs.findById(orgId).ifPresent(o -> {
            Map<String, String> all = new HashMap<>(params);
            all.put("organization", Objects.toString(o.getName(), ""));
            notifications.notify(o.getOwnerUserId(), type, orgId, null, all, "/settings/billing");
        });
    }

    private String nextNumber() {
        int year = Year.now(ZoneOffset.UTC).getValue();
        return String.format("INV-%d-%06d", year, sequences.next("PLATFORM", "invoice-" + year));
    }

    private static long monthly(long price, PlanCatalog.Cycle c) { return c == PlanCatalog.Cycle.YEARLY ? price / 12 : price; }
}
