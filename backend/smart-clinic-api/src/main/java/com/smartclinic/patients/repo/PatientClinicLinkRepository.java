package com.smartclinic.patients.repo;

import com.smartclinic.patients.domain.PatientClinicLink;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Clinic-scoped finders only. */
public interface PatientClinicLinkRepository extends MongoRepository<PatientClinicLink, String> {
    Optional<PatientClinicLink> findByClinicIdAndPatientIdAndStatus(String clinicId, String patientId, String status);
    Optional<PatientClinicLink> findByClinicIdAndPatientId(String clinicId, String patientId);
    /** Patient-side only: used by the portal to list the patient's own connections. */
    List<PatientClinicLink> findByPatientIdAndStatus(String patientId, String status);
    List<PatientClinicLink> findTop5ByClinicIdAndDemographicsPhone(String clinicId, String phone);
    List<PatientClinicLink> findTop5ByClinicIdAndSearchNameAndDateOfBirth(String clinicId, String searchName, LocalDate dob);
}
