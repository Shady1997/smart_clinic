package com.smartclinic.jobs;

import com.smartclinic.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Polls background_jobs and runs them. Claiming uses an atomic findAndModify, so several API/worker
 * instances can poll safely. Stuck RUNNING jobs (crashed worker) are re-claimed after their lock expires.
 * Retries back off exponentially; after maxAttempts the job is DEAD and visible to operations.
 */
@Component
public class JobWorker {
    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);
    private static final Duration LOCK = Duration.ofMinutes(10);
    private static final int BATCH = 5;

    private final MongoTemplate mongo;
    private final Map<String, JobHandler> handlers;
    private final boolean enabled;
    private final String workerId = ManagementFactory.getRuntimeMXBean().getName();

    public JobWorker(MongoTemplate mongo, List<JobHandler> handlers, AppProperties props) {
        this.mongo = mongo;
        this.handlers = handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
        this.enabled = props.jobs() == null || props.jobs().workerEnabled();
        log.info("Background worker {} with handlers {}", enabled ? "enabled" : "disabled", this.handlers.keySet());
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval:PT2S}", initialDelayString = "PT5S")
    public void poll() {
        if (!enabled) return;
        for (int i = 0; i < BATCH; i++) {
            BackgroundJob job = claim();
            if (job == null) return;
            run(job);
        }
    }

    BackgroundJob claim() {
        Instant now = Instant.now();
        Query q = new Query(new Criteria().orOperator(
                Criteria.where("status").is(BackgroundJob.Status.PENDING).and("runAt").lte(now),
                Criteria.where("status").is(BackgroundJob.Status.RUNNING).and("lockedUntil").lt(now)))
                .with(org.springframework.data.domain.Sort.by("runAt")).limit(1);
        Update u = new Update().set("status", BackgroundJob.Status.RUNNING).set("lockedUntil", now.plus(LOCK))
                .set("lockedBy", workerId).inc("attempts", 1);
        return mongo.findAndModify(q, u, FindAndModifyOptions.options().returnNew(true), BackgroundJob.class);
    }

    void run(BackgroundJob job) {
        JobHandler h = handlers.get(job.getType());
        try {
            if (h == null) throw new IllegalStateException("No handler for " + job.getType());
            h.handle(job);
            finish(job, BackgroundJob.Status.SUCCEEDED, null, null);
        } catch (Exception e) {
            String err = e.getClass().getSimpleName();
            if (job.getAttempts() >= job.getMaxAttempts()) {
                log.error("Job {} ({}) is DEAD after {} attempts: {}", job.getId(), job.getType(), job.getAttempts(), err);
                finish(job, BackgroundJob.Status.DEAD, err, null);
                if (h != null) {
                    try { h.onDead(job); } catch (Exception ignored) { /* best effort */ }
                }
            } else {
                Duration backoff = Duration.ofSeconds((long) (10 * Math.pow(2, job.getAttempts() - 1)));
                log.warn("Job {} ({}) failed attempt {}: {} — retrying in {}s", job.getId(), job.getType(), job.getAttempts(), err, backoff.toSeconds());
                finish(job, BackgroundJob.Status.PENDING, err, Instant.now().plus(backoff));
            }
        }
    }

    private void finish(BackgroundJob job, BackgroundJob.Status status, String error, Instant retryAt) {
        Update u = new Update().set("status", status).unset("lockedUntil").unset("lockedBy");
        if (error != null) u.set("lastError", error);
        if (retryAt != null) u.set("runAt", retryAt);
        if (status == BackgroundJob.Status.SUCCEEDED || status == BackgroundJob.Status.DEAD) {
            Instant now = Instant.now();
            u.set("completedAt", now).set("expireAt", now.plus(Duration.ofDays(30)));
        }
        mongo.updateFirst(new Query(Criteria.where("_id").is(job.getId())), u, BackgroundJob.class);
    }
}
