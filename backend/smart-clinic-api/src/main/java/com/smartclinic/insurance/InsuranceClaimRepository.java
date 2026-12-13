package com.smartclinic.insurance;

import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface InsuranceClaimRepository extends MongoRepository<InsuranceClaim, String> {
    List<InsuranceClaim> findTop300ByClinicIdOrderByCreatedAtDesc(String clinicId);
    List<InsuranceClaim> findTop300ByClinicIdAndStatusOrderByCreatedAtDesc(String clinicId, InsuranceClaim.Status status);
    List<InsuranceClaim> findByClinicIdAndPatientIdOrderByCreatedAtDesc(String clinicId, String patientId);
    Optional<InsuranceClaim> findByIdAndClinicId(String id, String clinicId);
    long countByClinicId(String clinicId);
}
