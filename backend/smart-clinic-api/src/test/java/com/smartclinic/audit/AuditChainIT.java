package com.smartclinic.audit;

import com.smartclinic.audit.chain.AuditChainEntry;
import com.smartclinic.audit.chain.AuditChainService;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The audit hash chain detects edited and deleted audit events. */
class AuditChainIT extends IntegrationTestBase {
    @Autowired MongoTemplate mongo;
    @Autowired AuditChainService chain;

    private AuditEvent event(String org, String action, Instant at) {
        var e = new AuditEvent();
        e.setOrganizationId(org);
        e.setAction(action);
        e.setResourceType("TEST");
        e.setResourceId("r1");
        e.setOutcome(AuditOutcome.SUCCESS);
        e.setOccurredAt(at);
        e.setDetails(Map.of("count", 3, "reason", "check"));
        return mongo.insert(e);
    }

    @Test
    void sealedEventsVerifyAndTamperingIsFound() {
        String org = "chain-org-" + System.nanoTime();
        Instant old = Instant.now().minus(Duration.ofMinutes(5));
        AuditEvent a = event(org, "A", old);
        AuditEvent b = event(org, "B", old.plusSeconds(1));
        AuditEvent c = event(org, "C", old.plusSeconds(2));
        event(org, "TOO_NEW", Instant.now()); // not sealed until it has settled

        chain.seal(Instant.now().minus(Duration.ofHours(1)));
        assertThat(mongo.count(new Query(Criteria.where("chain").is("org:" + org)), AuditChainEntry.class)).isEqualTo(3);
        chain.seal(Instant.now().minus(Duration.ofHours(1))); // sealing again changes nothing
        assertThat(mongo.count(new Query(Criteria.where("chain").is("org:" + org)), AuditChainEntry.class)).isEqualTo(3);
        assertThat(chain.verify().problems()).noneMatch(p -> p.chain().equals("org:" + org));

        mongo.updateFirst(new Query(Criteria.where("_id").is(b.getId())), new Update().set("actorId", "someone-else"), AuditEvent.class);
        mongo.remove(new Query(Criteria.where("_id").is(c.getId())), AuditEvent.class);
        var problems = chain.verify().problems().stream().filter(p -> p.chain().equals("org:" + org)).toList();
        assertThat(problems).extracting(AuditChainService.Problem::kind).containsExactly("EVENT_CHANGED", "EVENT_DELETED");
        assertThat(problems.get(0).eventId()).isEqualTo(b.getId());
        assertThat(a.getId()).isNotNull();
    }
}
