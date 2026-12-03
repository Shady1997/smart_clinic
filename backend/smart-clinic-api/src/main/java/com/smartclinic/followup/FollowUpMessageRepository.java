package com.smartclinic.followup;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface FollowUpMessageRepository extends MongoRepository<FollowUpMessage, String> {
    List<FollowUpMessage> findByPlanIdOrderByCreatedAtAsc(String planId);
}
