package com.smartclinic.notifications;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface NotificationRepository extends MongoRepository<Notification, String> {
    Page<Notification> findByRecipientUserIdOrderByCreatedAtDesc(String userId, Pageable page);
    Page<Notification> findByRecipientUserIdAndReadAtIsNullOrderByCreatedAtDesc(String userId, Pageable page);
    long countByRecipientUserIdAndReadAtIsNull(String userId);
    Optional<Notification> findByIdAndRecipientUserId(String id, String userId);
}
