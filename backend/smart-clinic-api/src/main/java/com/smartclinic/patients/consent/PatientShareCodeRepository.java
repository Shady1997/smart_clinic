package com.smartclinic.patients.consent;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PatientShareCodeRepository extends MongoRepository<PatientShareCode, String> {
    Optional<PatientShareCode> findByCodeHash(String codeHash);
    List<PatientShareCode> findByPatientIdAndUsedAtIsNull(String patientId);
}
