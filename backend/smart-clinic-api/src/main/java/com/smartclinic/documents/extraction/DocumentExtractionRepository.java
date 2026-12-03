package com.smartclinic.documents.extraction;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface DocumentExtractionRepository extends MongoRepository<DocumentExtraction, String> {
    Optional<DocumentExtraction> findByDocumentIdAndClinicId(String documentId, String clinicId);
    Optional<DocumentExtraction> findByDocumentId(String documentId);
}
