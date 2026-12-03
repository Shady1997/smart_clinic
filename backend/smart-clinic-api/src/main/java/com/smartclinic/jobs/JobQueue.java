package com.smartclinic.jobs;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;

@Service
public class JobQueue {
    private final MongoTemplate mongo;

    public JobQueue(MongoTemplate mongo) { this.mongo = mongo; }

    /** Joins the caller's MongoDB transaction when there is one. */
    public BackgroundJob enqueue(String type, String organizationId, String clinicId, Map<String, String> payload) {
        return enqueueAt(type, organizationId, clinicId, payload, Instant.now());
    }

    /** Schedules a job for later, e.g. an appointment reminder. */
    public BackgroundJob enqueueAt(String type, String organizationId, String clinicId, Map<String, String> payload, Instant runAt) {
        var j = new BackgroundJob();
        j.setType(type);
        j.setOrganizationId(organizationId);
        j.setClinicId(clinicId);
        j.setPayload(payload);
        j.setRunAt(runAt);
        j.setCreatedAt(Instant.now());
        return mongo.insert(j);
    }
}
