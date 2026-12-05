package com.smartclinic.profiles;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClinicProfileRepository extends MongoRepository<ClinicProfile, String> {
    Optional<ClinicProfile> findByClinicId(String clinicId);
    Optional<ClinicProfile> findBySlug(String slug);
    List<ClinicProfile> findByClinicIdIn(Collection<String> clinicIds);
}
