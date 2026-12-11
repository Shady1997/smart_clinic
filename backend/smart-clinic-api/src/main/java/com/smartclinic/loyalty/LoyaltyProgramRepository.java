package com.smartclinic.loyalty;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface LoyaltyProgramRepository extends MongoRepository<LoyaltyProgram, String> {
    Optional<LoyaltyProgram> findByClinicId(String clinicId);
}
