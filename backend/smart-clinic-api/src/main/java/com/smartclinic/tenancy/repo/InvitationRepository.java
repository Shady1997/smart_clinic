package com.smartclinic.tenancy.repo;

import com.smartclinic.tenancy.domain.Invitation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends MongoRepository<Invitation, String> {
    Optional<Invitation> findByTokenHash(String tokenHash);
    List<Invitation> findByClinicIdAndStatus(String clinicId, Invitation.Status status);
    boolean existsByClinicIdAndEmailAndStatus(String clinicId, String email, Invitation.Status status);
    java.util.List<com.smartclinic.tenancy.domain.Invitation> findByOrganizationIdAndStatus(String organizationId, com.smartclinic.tenancy.domain.Invitation.Status status);
}
