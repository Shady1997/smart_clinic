package com.smartclinic.ops.lock;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * "Only one copy of the API does this right now": a lease kept in MongoDB (collection scheduler_locks), like
 * ShedLock. A copy that crashes while holding it loses it when the lease runs out. Used by scheduled tasks
 * (audit sealing, automations, nightly checks) when several copies run on Kubernetes.
 */
@Component
public class LeaseLock {
    static final String COLLECTION = "scheduler_locks";
    private final MongoTemplate mongo;
    private final String owner = ManagementFactory.getRuntimeMXBean().getName();

    public LeaseLock(MongoTemplate mongo) { this.mongo = mongo; }

    /** Runs the task if this copy gets the lease; returns false if another copy holds it. */
    public boolean runExclusively(String name, Duration lease, Runnable task) {
        if (!acquire(name, lease)) return false;
        try {
            task.run();
        } finally {
            release(name);
        }
        return true;
    }

    boolean acquire(String name, Duration lease) {
        Instant now = Instant.now();
        Query free = new Query(Criteria.where("_id").is(name).orOperator(
                Criteria.where("lockedUntil").lte(now), Criteria.where("owner").is(owner)));
        Update take = new Update().set("lockedUntil", now.plus(lease)).set("owner", owner).set("lockedAt", now);
        try {
            return mongo.findAndModify(free, take, FindAndModifyOptions.options().upsert(true).returnNew(true), Map.class, COLLECTION) != null;
        } catch (DuplicateKeyException e) {
            return false; // the lock exists and another copy holds it (upsert raced with the existing document)
        }
    }

    void release(String name) {
        mongo.updateFirst(new Query(Criteria.where("_id").is(name).and("owner").is(owner)),
                new Update().set("lockedUntil", Instant.now()), COLLECTION);
    }
}
