package com.smartclinic.chat.domain;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface ChatAttachmentRepository extends MongoRepository<ChatAttachment, String> {
    List<ChatAttachment> findByIdInAndSessionId(Collection<String> ids, String sessionId);
}
