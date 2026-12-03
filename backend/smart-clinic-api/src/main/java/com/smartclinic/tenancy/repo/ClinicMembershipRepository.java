package com.smartclinic.tenancy.repo;

import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.domain.MembershipStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ClinicMembershipRepository extends MongoRepository<ClinicMembership, String> {
    Optional<ClinicMembership> findByClinicIdAndUserIdAndStatus(String clinicId, String userId, MembershipStatus s);
    Optional<ClinicMembership> findByClinicIdAndUserId(String clinicId, String userId);
    Optional<ClinicMembership> findByIdAndClinicId(String id, String clinicId);
    List<ClinicMembership> findByUserIdAndStatus(String userId, MembershipStatus s);
    List<ClinicMembership> findByClinicIdAndStatusNot(String clinicId, MembershipStatus s);
    List<ClinicMembership> findByOrganizationIdAndStatus(String organizationId, MembershipStatus status);
}
