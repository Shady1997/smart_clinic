package com.smartclinic.patients.consent;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PatientConsentRepository extends MongoRepository<PatientConsent, String> {
    List<PatientConsent> findByPatientIdAndClinicIdOrderByGrantedAtDesc(String patientId, String clinicId);
    Optional<PatientConsent> findFirstByPatientIdAndClinicIdAndTypeAndStatus(String patientId, String clinicId,
                                                                             ConsentType type, PatientConsent.Status status);
    Optional<PatientConsent> findByIdAndPatientIdAndClinicId(String id, String patientId, String clinicId);
}
