package com.smartclinic.tenancy.repo;

import com.smartclinic.tenancy.domain.Organization;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface OrganizationRepository extends MongoRepository<Organization, String> {
    boolean existsBySlug(String slug);
}
