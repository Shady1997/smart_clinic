package com.smartclinic.specialty;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SpecialtyTemplateRepository extends MongoRepository<SpecialtyTemplate, String> {
    Optional<SpecialtyTemplate> findByOwnerKeyAndCodeAndVersion(String ownerKey, String code, int version);
    List<SpecialtyTemplate> findByOwnerKeyInAndStatus(Collection<String> ownerKeys, SpecialtyTemplate.Status status);
    List<SpecialtyTemplate> findByOwnerKeyIn(Collection<String> ownerKeys);
    List<SpecialtyTemplate> findByOwnerKeyAndCodeOrderByVersionDesc(String ownerKey, String code);
    long countByOwnerKey(String ownerKey);
}
