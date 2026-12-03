package com.smartclinic.medications;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface MedicationDatasetRepository extends MongoRepository<MedicationDataset, String> {}
