package com.smartclinic.insurance;

import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface PatientCoverageRepository extends MongoRepository<PatientCoverage, String> {
    List<PatientCoverage> findByClinicIdAndPatientIdOrderByValidFromDesc(String clinicId, String patientId);
    Optional<PatientCoverage> findByIdAndClinicId(String id, String clinicId);
}
