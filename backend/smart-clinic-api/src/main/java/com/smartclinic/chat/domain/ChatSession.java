package com.smartclinic.chat.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Blueprint 4.13. Participants are exactly one doctor and one patient; nobody else can read it. */
@Getter
@Setter
@Document("chat_sessions")
@CompoundIndexes({
        @CompoundIndex(name = "doctor_status", def = "{'clinicId': 1, 'doctorId': 1, 'status': 1, 'lastMessageAt': -1}"),
        @CompoundIndex(name = "patient_user", def = "{'patientUserId': 1, 'createdAt': -1}")
})
public class ChatSession extends BaseDocument {
    public enum Type { PAID_URGENT }

    private String organizationId;
    private String clinicId;
    private String clinicName;
    private String doctorId;
    private String doctorName;
    private String patientId;
    private String patientUserId;
    private String patientName;
    private Type type = Type.PAID_URGENT;
    private String paymentId;
    private long priceMinor;
    private String currency;
    private ChatStatus status;
    private String emergencyNumber;
    private Instant openedAt;
    private Instant expiresAt;
    private Instant closedAt;
    private String closedBy;
    /** Optional note from the doctor when closing, shown to the patient. */
    private String summary;
    private boolean doctorNotificationsMuted;
    private boolean doctorReplied;
    private Instant lastMessageAt;
    private int unreadForDoctor;
    private int unreadForPatient;
}
