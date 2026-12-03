package com.smartclinic.clinical.repo;

import com.smartclinic.clinical.domain.MedicalVisit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

/** Clinic-scoped finders only. */
public interface MedicalVisitRepository extends MongoRepository<MedicalVisit, String> {
    Optional<MedicalVisit> findByIdAndClinicId(String id, String clinicId);
    Page<MedicalVisit> findByClinicIdAndPatientIdOrderByVisitDateDesc(String clinicId, String patientId, Pageable page);
}
