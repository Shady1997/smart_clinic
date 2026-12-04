package com.smartclinic.privacy;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** A data-subject request handled by the platform (currently: account deletion). */
@Getter
@Setter
@Document("data_requests")
public class DataRequest {
    public enum Type { ACCOUNT_DELETION }
    public enum Status { PENDING, COMPLETED, REJECTED, CANCELLED }

    @Id
    private String id;
    @Indexed
    private String userId;
    private String userType;
    private Type type = Type.ACCOUNT_DELETION;
    private Status status = Status.PENDING;
    private String reason;
    private Instant createdAt;
    /** Legal deadline guidance: most data-protection laws expect an answer within 30 days. */
    private Instant dueBy;
    private Instant processedAt;
    private String processedBy;
    private String adminNote;
}
