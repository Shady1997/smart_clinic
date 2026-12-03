package com.smartclinic.authorization;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface CustomRoleRepository extends MongoRepository<CustomRole, String> {
    List<CustomRole> findByIdInAndOrganizationIdAndActiveTrue(Collection<String> ids, String organizationId);
    List<CustomRole> findByOrganizationIdAndActiveTrue(String organizationId);
}
