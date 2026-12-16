package com.smartclinic.audit.chain;

import com.smartclinic.audit.AuditEvent;
import com.smartclinic.ops.lock.LeaseLock;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tamper-evident audit log. Audit events are written as before (insert-only); a sealer then links each new event
 * into its organization's hash chain (collection audit_chain). Sealing runs in the background, under a lease, so
 * writing an audit event never waits or conflicts — events are sealed within about a minute.
 *
 * Verification recomputes every link: a changed event, a deleted event, a deleted or edited link all show up.
 * Each chain's latest hash is also written to the log (AUDIT_CHAIN_HEAD), which Fluent Bit ships to OpenSearch —
 * a copy outside the database, so even rewriting the whole chain is detectable.
 */
@Service
public class AuditChainService {
    private static final Logger log = LoggerFactory.getLogger(AuditChainService.class);
    static final String PLATFORM_CHAIN = "platform";
    /** Events younger than this aren't sealed yet, so a slow transaction can still commit its event in order. */
    static final Duration SETTLE = Duration.ofSeconds(60);
    private static final int BATCH = 2000;

    public record Problem(String chain, long seq, String eventId, String kind) {}
    public record Report(Instant checkedAt, long linksChecked, int chains, long unsealedOlderThanHour, boolean intact, List<Problem> problems) {}

    private final MongoTemplate mongo;
    private final LeaseLock lock;
    private final AtomicReference<Report> lastReport = new AtomicReference<>();

    public AuditChainService(MongoTemplate mongo, LeaseLock lock, MeterRegistry metrics) {
        this.mongo = mongo;
        this.lock = lock;
        Gauge.builder("smartclinic_audit_chain_broken", () -> {
            Report r = lastReport.get();
            return r == null ? 0 : r.problems().size();
        }).description("Problems found by the last audit-chain verification (0 = intact)").register(metrics);
    }

    @Scheduled(fixedDelayString = "${app.audit.seal-interval:PT30S}", initialDelayString = "${app.audit.seal-initial-delay:PT40S}")
    public void sealRecent() {
        lock.runExclusively("audit-seal", Duration.ofMinutes(5), () -> seal(Instant.now().minus(Duration.ofHours(2))));
    }

    /** Hourly catch-up for events that arrived late (e.g. a copy's clock was behind). */
    @Scheduled(cron = "${app.audit.catch-up-cron:0 7 * * * *}")
    public void sealBacklog() {
        lock.runExclusively("audit-seal", Duration.ofMinutes(15), () -> seal(Instant.now().minus(Duration.ofDays(7))));
    }

    @Scheduled(cron = "${app.audit.verify-cron:0 30 3 * * *}")
    public void nightlyVerify() {
        lock.runExclusively("audit-verify", Duration.ofHours(1), () -> {
            Report r = verify();
            if (!r.intact()) log.error("AUDIT_CHAIN_BROKEN problems={} first={}", r.problems().size(), r.problems().get(0));
            else log.info("Audit chain verified: {} links in {} chains intact", r.linksChecked(), r.chains());
        });
    }

    /** Links every not-yet-sealed event from {@code since} until a minute ago. Returns how many were sealed. */
    public int seal(Instant since) {
        Instant until = Instant.now().minus(SETTLE);
        int sealed = 0;
        {
            List<AuditEvent> events = mongo.find(new Query(Criteria.where("occurredAt").gte(since).lt(until))
                    .with(Sort.by("occurredAt", "_id")), AuditEvent.class);
            if (events.isEmpty()) return sealed;
            Set<String> done = new HashSet<>();
            for (int i = 0; i < events.size(); i += BATCH) {
                List<String> ids = events.subList(i, Math.min(events.size(), i + BATCH)).stream().map(AuditEvent::getId).toList();
                mongo.find(new Query(Criteria.where("eventId").in(ids)), AuditChainEntry.class).forEach(c -> done.add(c.getEventId()));
            }
            List<AuditEvent> todo = events.stream().filter(e -> !done.contains(e.getId())).toList();
            if (todo.isEmpty()) return sealed;
            Map<String, List<AuditEvent>> byChain = todo.stream()
                    .collect(Collectors.groupingBy(AuditChainService::chainOf, LinkedHashMap::new, Collectors.toList()));
            for (var entry : byChain.entrySet()) sealed += append(entry.getKey(), entry.getValue());
        }
        return sealed;
    }

    private int append(String chain, List<AuditEvent> events) {
        AuditChainEntry head = mongo.findOne(new Query(Criteria.where("chain").is(chain)).with(Sort.by(Sort.Direction.DESC, "seq")).limit(1), AuditChainEntry.class);
        long seq = head == null ? 0 : head.getSeq();
        String prev = head == null ? AuditFingerprint.GENESIS : head.getHash();
        int n = 0;
        for (AuditEvent e : events) {
            var link = new AuditChainEntry();
            link.setChain(chain);
            link.setSeq(seq + 1);
            link.setEventId(e.getId());
            link.setEventHash(AuditFingerprint.event(e));
            link.setPrevHash(prev);
            link.setHash(AuditFingerprint.link(prev, seq + 1, link.getEventHash()));
            link.setSealedAt(Instant.now());
            try {
                mongo.insert(link);
            } catch (DuplicateKeyException dup) {
                return n; // another sealer got there first (lease expired mid-run); the next pass continues
            }
            seq++;
            prev = link.getHash();
            n++;
        }
        log.info("AUDIT_CHAIN_HEAD chain={} seq={} hash={}", chain, seq, prev);
        return n;
    }

    public Report verify() {
        List<Problem> problems = new ArrayList<>();
        long checked = 0;
        List<String> chains = mongo.findDistinct(new Query(), "chain", AuditChainEntry.class, String.class);
        for (String chain : chains) {
            long expectSeq = 1;
            String prev = AuditFingerprint.GENESIS;
            long from = 0;
            while (true) {
                List<AuditChainEntry> links = mongo.find(new Query(Criteria.where("chain").is(chain).and("seq").gt(from))
                        .with(Sort.by("seq")).limit(BATCH), AuditChainEntry.class);
                if (links.isEmpty()) break;
                Map<String, AuditEvent> events = mongo.find(new Query(Criteria.where("_id").in(links.stream().map(AuditChainEntry::getEventId).toList())), AuditEvent.class)
                        .stream().collect(Collectors.toMap(AuditEvent::getId, Function.identity()));
                for (AuditChainEntry l : links) {
                    checked++;
                    if (l.getSeq() != expectSeq) add(problems, new Problem(chain, expectSeq, null, "LINK_MISSING"));
                    AuditEvent e = events.get(l.getEventId());
                    if (e == null) add(problems, new Problem(chain, l.getSeq(), l.getEventId(), "EVENT_DELETED"));
                    else if (!AuditFingerprint.event(e).equals(l.getEventHash())) add(problems, new Problem(chain, l.getSeq(), l.getEventId(), "EVENT_CHANGED"));
                    if (!prev.equals(l.getPrevHash()) || !AuditFingerprint.link(l.getPrevHash(), l.getSeq(), l.getEventHash()).equals(l.getHash())) {
                        add(problems, new Problem(chain, l.getSeq(), l.getEventId(), "LINK_CHANGED"));
                    }
                    prev = l.getHash();
                    expectSeq = l.getSeq() + 1;
                    from = l.getSeq();
                }
            }
        }
        long unsealed = countUnsealed(Instant.now().minus(Duration.ofDays(7)), Instant.now().minus(Duration.ofHours(1)));
        Report r = new Report(Instant.now(), checked, chains.size(), unsealed, problems.isEmpty(), List.copyOf(problems));
        lastReport.set(r);
        return r;
    }

    public Optional<Report> lastReport() { return Optional.ofNullable(lastReport.get()); }

    private long countUnsealed(Instant from, Instant to) {
        List<String> ids = mongo.find(new Query(Criteria.where("occurredAt").gte(from).lt(to)), AuditEvent.class).stream().map(AuditEvent::getId).toList();
        if (ids.isEmpty()) return 0;
        long sealed = 0;
        for (int i = 0; i < ids.size(); i += BATCH) {
            sealed += mongo.count(new Query(Criteria.where("eventId").in(ids.subList(i, Math.min(ids.size(), i + BATCH)))), AuditChainEntry.class);
        }
        return ids.size() - sealed;
    }

    private static void add(List<Problem> problems, Problem p) {
        if (problems.size() < 50) problems.add(p);
    }

    static String chainOf(AuditEvent e) {
        return e.getOrganizationId() == null || e.getOrganizationId().isBlank() ? PLATFORM_CHAIN : "org:" + e.getOrganizationId();
    }
}
