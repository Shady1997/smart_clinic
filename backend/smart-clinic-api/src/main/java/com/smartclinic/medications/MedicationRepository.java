package com.smartclinic.medications;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface MedicationRepository extends MongoRepository<Medication, String> {
    Optional<Medication> findByIdAndCountryCode(String id, String countryCode);
    List<Medication> findTop50ByCountryCodeAndIngredientKeyAndActiveTrue(String countryCode, String ingredientKey);
    Optional<Medication> findByCountryCodeAndExternalCode(String countryCode, String externalCode);
    long countByCountryCode(String countryCode);
}
