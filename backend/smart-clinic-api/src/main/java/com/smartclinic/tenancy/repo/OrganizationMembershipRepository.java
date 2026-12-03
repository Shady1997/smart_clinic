package com.smartclinic.tenancy.repo;

import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.domain.OrganizationMembership;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface OrganizationMembershipRepository extends MongoRepository<OrganizationMembership, String> {
    Optional<OrganizationMembership> findByOrganizationIdAndUserIdAndStatus(String orgId, String userId, MembershipStatus s);
    Optional<OrganizationMembership> findByOrganizationIdAndUserId(String orgId, String userId);
    List<OrganizationMembership> findByUserIdAndStatus(String userId, MembershipStatus s);
}
