package com.smartclinic.audit.chain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One link of the tamper-evident audit chain. Each audit event gets a link with a running number per chain
 * (one chain per organization, one for platform events) and hash = SHA-256(previous hash + event fingerprint).
 * Changing or deleting an audit event, or a link, breaks every hash after it. Insert-only, like audit_logs.
 */
@Getter
@Setter
@Document("audit_chain")
@CompoundIndex(name = "chain_seq", def = "{'chain': 1, 'seq': 1}", unique = true)
@CompoundIndex(name = "event", def = "{'eventId': 1}", unique = true)
public class AuditChainEntry {
    @Id
    private String id;
    private String chain;
    private long seq;
    private String eventId;
    private String eventHash;
    private String prevHash;
    private String hash;
    private Instant sealedAt;
}
