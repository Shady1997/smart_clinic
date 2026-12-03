package com.smartclinic.chat.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

/** Persisted chat message (messages survive reconnects; the socket only announces them). */
@Getter
@Setter
@Document("chat_messages")
@CompoundIndex(name = "session_time", def = "{'sessionId': 1, 'createdAt': 1}")
public class ChatMessage {
    public enum Sender { PATIENT, DOCTOR, SYSTEM }

    @Id
    private String id;
    private String sessionId;
    private String clinicId;
    private Sender sender;
    private String senderUserId;
    private String text;
    /** System messages carry a key the client translates (e.g. CHAT_OPENED). */
    private String systemKey;
    private List<String> attachmentIds;
    private Instant createdAt;
}
