package com.smartclinic.ai.service;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface AiSuggestionRepository extends MongoRepository<AiSuggestion, String> {
    Optional<AiSuggestion> findByIdAndClinicId(String id, String clinicId);
    List<AiSuggestion> findTop30ByClinicIdAndPatientIdOrderByCreatedAtDesc(String clinicId, String patientId);
    List<AiSuggestion> findByClinicIdAndVisitIdOrderByCreatedAtDesc(String clinicId, String visitId);
}
