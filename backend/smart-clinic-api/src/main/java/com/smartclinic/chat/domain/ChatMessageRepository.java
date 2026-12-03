package com.smartclinic.chat.domain;

import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;

public interface ChatMessageRepository extends MongoRepository<ChatMessage, String> {
    List<ChatMessage> findBySessionIdOrderByCreatedAtDesc(String sessionId, Pageable page);
    List<ChatMessage> findBySessionIdAndCreatedAtBeforeOrderByCreatedAtDesc(String sessionId, Instant before, Pageable page);
}
