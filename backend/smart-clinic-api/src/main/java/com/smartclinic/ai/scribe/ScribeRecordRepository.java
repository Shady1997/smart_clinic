package com.smartclinic.ai.scribe;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ScribeRecordRepository extends MongoRepository<ScribeRecord, String> {
    Optional<ScribeRecord> findByIdAndClinicId(String id, String clinicId);
}
