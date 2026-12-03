package com.smartclinic.patients.service;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.Map;

/** Atomic per-clinic counters (e.g. medical record numbers). */
@Service
public class ClinicSequenceService {
    private final MongoTemplate mongo;

    public ClinicSequenceService(MongoTemplate mongo) { this.mongo = mongo; }

    @SuppressWarnings("unchecked")
    public long next(String clinicId, String name) {
        var doc = mongo.findAndModify(
                new Query(Criteria.where("_id").is(clinicId + ":" + name)),
                new Update().inc("value", 1L),
                FindAndModifyOptions.options().upsert(true).returnNew(true),
                Map.class, "sequences");
        return ((Number) doc.get("value")).longValue();
    }
}
