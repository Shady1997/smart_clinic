package com.smartclinic.chat.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Image or PDF sent in a chat. Scanned and type-checked like medical documents; private to the two participants. */
@Getter
@Setter
@Document("chat_attachments")
public class ChatAttachment {
    @Id
    private String id;
    @Indexed
    private String sessionId;
    private String clinicId;
    private String uploadedBy;
    private String fileName;
    private String contentType;
    private String mediaKind;
    private long sizeBytes;
    private String sha256;
    private String storageKey;
    private Instant createdAt;
}
