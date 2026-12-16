package com.smartclinic.invoicing;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface BillingSettingsRepository extends MongoRepository<BillingSettings, String> {
    Optional<BillingSettings> findByClinicId(String clinicId);
}
