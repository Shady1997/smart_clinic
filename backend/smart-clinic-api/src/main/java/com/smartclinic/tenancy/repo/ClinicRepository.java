package com.smartclinic.tenancy.repo;

import com.smartclinic.tenancy.domain.Clinic;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Every finder is organization-scoped; there is intentionally no unscoped lookup by id in services. */
public interface ClinicRepository extends MongoRepository<Clinic, String> {
    Optional<Clinic> findByIdAndOrganizationId(String id, String organizationId);
    List<Clinic> findByOrganizationId(String organizationId);
    List<Clinic> findByOrganizationIdAndIdIn(String organizationId, Collection<String> ids);
    long countByOrganizationId(String organizationId);
}
