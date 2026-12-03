package com.smartclinic.followup;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FollowUpEscalationRepository extends MongoRepository<FollowUpEscalation, String> {
    List<FollowUpEscalation> findByPlanIdOrderByCreatedAtDesc(String planId);
    List<FollowUpEscalation> findByClinicIdAndStatusInOrderByCreatedAtDesc(String clinicId, Collection<FollowUpEscalation.Status> statuses);
    Optional<FollowUpEscalation> findByIdAndPlanId(String id, String planId);
}
