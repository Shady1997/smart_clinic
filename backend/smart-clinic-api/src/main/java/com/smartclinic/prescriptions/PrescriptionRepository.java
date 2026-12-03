package com.smartclinic.prescriptions;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends MongoRepository<Prescription, String> {
    Optional<Prescription> findByIdAndClinicId(String id, String clinicId);
    List<Prescription> findByClinicIdAndVisitIdOrderByCreatedAtDesc(String clinicId, String visitId);
    List<Prescription> findByClinicIdAndPatientIdOrderByCreatedAtDesc(String clinicId, String patientId);
    List<Prescription> findByClinicIdAndPatientIdAndStatusAndFinalizedAtAfter(String clinicId, String patientId, Prescription.Status status, Instant after);
    List<Prescription> findByPatientIdAndStatusInOrderByFinalizedAtDesc(String patientId, Collection<Prescription.Status> statuses);
    Optional<Prescription> findByIdAndPatientId(String id, String patientId);
}
