package com.smartclinic.patients.repo;

import com.smartclinic.patients.domain.Patient;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface PatientRepository extends MongoRepository<Patient, String> {
    Optional<Patient> findByIdentityNationalIdSearchHash(String hash);
    Optional<Patient> findByPlatformUserId(String userId);
}
