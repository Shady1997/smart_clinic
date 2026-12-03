package com.smartclinic.jobs;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

/**
 * Durable job (transactional outbox + work queue in one). Written in the same MongoDB transaction
 * as the business change, so a job can't be lost or created without its data. At-least-once:
 * handlers must be idempotent. Payload holds ids only — never clinical content.
 */
@Getter
@Setter
@Document("background_jobs")
@CompoundIndex(name = "claim", def = "{'status': 1, 'runAt': 1}")
public class BackgroundJob {
    public enum Status { PENDING, RUNNING, SUCCEEDED, DEAD, DISMISSED }

    @Id
    private String id;
    private String type;
    private String organizationId;
    private String clinicId;
    private Map<String, String> payload;
    private Status status = Status.PENDING;
    private int attempts;
    private int maxAttempts = 5;
    private Instant runAt;
    private Instant lockedUntil;
    private String lockedBy;
    /** Error class/code only, never message text that could contain patient data. */
    private String lastError;
    private Instant createdAt;
    private Instant completedAt;
    /** Finished jobs are purged after 30 days. */
    @Indexed(expireAfterSeconds = 0)
    private Instant expireAt;
}
