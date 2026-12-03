package com.smartclinic.followup;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FollowUpPlanRepository extends MongoRepository<FollowUpPlan, String> {
    Optional<FollowUpPlan> findByIdAndClinicId(String id, String clinicId);
    Optional<FollowUpPlan> findByIdAndPatientUserId(String id, String patientUserId);
    List<FollowUpPlan> findByClinicIdAndStatusInOrderByLastActivityAtDesc(String clinicId, Collection<FollowUpPlan.Status> statuses);
    List<FollowUpPlan> findByClinicIdAndPatientIdOrderByStartedAtDesc(String clinicId, String patientId);
    List<FollowUpPlan> findByPatientUserIdOrderByStartedAtDesc(String patientUserId);
    List<FollowUpPlan> findByClinicIdAndVisitIdAndStatus(String clinicId, String visitId, FollowUpPlan.Status status);
}
