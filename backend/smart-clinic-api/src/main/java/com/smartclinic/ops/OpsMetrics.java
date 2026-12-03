package com.smartclinic.ops;

import com.smartclinic.billing.Subscription;
import com.smartclinic.followup.FollowUpEscalation;
import com.smartclinic.jobs.BackgroundJob;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Operational gauges for Prometheus (read at scrape time; cheap indexed counts). Alert rules in
 * infrastructure/monitoring/alerts.yml use these. Counters for events (AI requests, rejected webhooks,
 * failed sign-ins) come from the audit trail via the same names in documentation/operations.md.
 * No metric carries patient data or identifiers.
 */
@Component
public class OpsMetrics {
    public OpsMetrics(MeterRegistry registry, MongoTemplate mongo) {
        Gauge.builder("smartclinic_jobs_dead", () -> mongo.count(new Query(Criteria.where("status").is(BackgroundJob.Status.DEAD)), BackgroundJob.class))
                .description("Background jobs that failed all retries").register(registry);
        Gauge.builder("smartclinic_jobs_overdue", () -> mongo.count(new Query(Criteria.where("status").is(BackgroundJob.Status.PENDING)
                        .and("runAt").lt(Instant.now().minus(Duration.ofMinutes(5)))), BackgroundJob.class))
                .description("Jobs waiting more than 5 minutes past their due time (worker stuck or overloaded)").register(registry);
        Gauge.builder("smartclinic_followup_urgent_open", () -> mongo.count(new Query(Criteria.where("level").is(FollowUpEscalation.Level.URGENT)
                        .and("status").is(FollowUpEscalation.Status.OPEN)), FollowUpEscalation.class))
                .description("Urgent follow-up alerts not yet seen by a doctor").register(registry);
        Gauge.builder("smartclinic_followup_urgent_unseen_15m", () -> mongo.count(new Query(Criteria.where("level").is(FollowUpEscalation.Level.URGENT)
                        .and("status").is(FollowUpEscalation.Status.OPEN).and("createdAt").lt(Instant.now().minus(Duration.ofMinutes(15)))), FollowUpEscalation.class))
                .description("Urgent follow-up alerts unseen for more than 15 minutes").register(registry);
        Gauge.builder("smartclinic_subscriptions_past_due", () -> mongo.count(new Query(Criteria.where("status").is(Subscription.Status.PAST_DUE)), Subscription.class))
                .register(registry);
        Gauge.builder("smartclinic_webhooks_rejected_1h", () -> mongo.count(new Query(Criteria.where("action").is("PAYMENT_WEBHOOK_REJECTED")
                        .and("occurredAt").gte(Instant.now().minus(Duration.ofHours(1)))), "audit_logs"))
                .description("Payment webhooks with invalid signatures in the last hour").register(registry);
        Gauge.builder("smartclinic_login_failures_15m", () -> mongo.count(new Query(Criteria.where("action").is("LOGIN").and("outcome").in("FAILURE", "DENIED")
                        .and("occurredAt").gte(Instant.now().minus(Duration.ofMinutes(15)))), "audit_logs"))
                .description("Failed sign-ins in the last 15 minutes").register(registry);
        Gauge.builder("smartclinic_ai_failed_1h", () -> mongo.count(new Query(Criteria.where("status").is("FAILED")
                        .and("createdAt").gte(Instant.now().minus(Duration.ofHours(1)))), "ai_suggestions"))
                .description("AI requests that failed in the last hour").register(registry);
    }
}
