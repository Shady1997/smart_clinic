package com.smartclinic.clinical.repo;

import com.smartclinic.clinical.domain.HistoryEntry;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface HistoryEntryRepository extends MongoRepository<HistoryEntry, String> {
    List<HistoryEntry> findByClinicIdAndPatientIdOrderByCreatedAtDesc(String clinicId, String patientId);
    Optional<HistoryEntry> findByIdAndClinicIdAndPatientId(String id, String clinicId, String patientId);
}
