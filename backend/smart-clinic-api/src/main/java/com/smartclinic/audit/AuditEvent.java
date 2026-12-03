package com.smartclinic.audit;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

/**
 * Append-only audit record (ADR-013). Written with insert() only; there is no
 * repository with save/delete for this collection. In production, also deny
 * update/remove on this collection at the MongoDB role level.
 */
@Getter
@Setter
@Document("audit_logs")
@CompoundIndexes({
        @CompoundIndex(name = "org_time", def = "{'organizationId': 1, 'occurredAt': -1}"),
        @CompoundIndex(name = "actor_time", def = "{'actorId': 1, 'occurredAt': -1}"),
        @CompoundIndex(name = "resource", def = "{'resourceType': 1, 'resourceId': 1, 'occurredAt': -1}")
})
public class AuditEvent {
    @Id
    private String id;
    private Instant occurredAt;
    private String actorId;
    private String organizationId;
    private String clinicId;
    private String action;
    private String resourceType;
    private String resourceId;
    private AuditOutcome outcome;
    private String requestId;
    private String ipAddress;
    /** Never put clinical content or identity numbers here. Ids and reason codes only. */
    private Map<String, Object> details;
}
