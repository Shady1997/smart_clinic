package com.smartclinic.documents.repo;

import com.smartclinic.documents.domain.MedicalDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface MedicalDocumentRepository extends MongoRepository<MedicalDocument, String> {
    Optional<MedicalDocument> findByIdAndClinicId(String id, String clinicId);
    List<MedicalDocument> findByClinicIdAndPatientIdOrderByCreatedAtDesc(String clinicId, String patientId);
}
