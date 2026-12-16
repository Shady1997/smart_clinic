package com.smartclinic.platform;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** A question or problem sent by a clinic to the Smart Clinic team, with the conversation that follows. */
@Getter
@Setter
@Document("support_tickets")
@CompoundIndex(name = "org_activity", def = "{'organizationId': 1, 'lastActivityAt': -1}")
public class SupportTicket extends BaseDocument {
    public enum Category { TECHNICAL, BILLING, ACCOUNT, FEATURE_REQUEST, OTHER }
    public enum Priority { NORMAL, URGENT }
    public enum Status { OPEN, WAITING_FOR_CLINIC, RESOLVED, CLOSED }

    private String number;
    private String organizationId;
    private String organizationName;
    private String clinicId;
    private String createdBy;
    private String createdByName;
    private String subject;
    private Category category = Category.OTHER;
    private Priority priority = Priority.NORMAL;
    private Status status = Status.OPEN;
    private List<Message> messages = new ArrayList<>();
    private Instant lastActivityAt;
    private boolean unreadBySupport = true;
    private boolean unreadByClinic;

    @Getter
    @Setter
    public static class Message {
        private String authorId;
        private String authorName;
        private boolean fromSupport;
        private String text;
        private Instant at;
    }
}
