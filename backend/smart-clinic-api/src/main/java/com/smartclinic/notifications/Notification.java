package com.smartclinic.notifications;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

/**
 * An in-app notification for one user. Stores a type + parameters, not rendered text, so the app
 * shows it in the reader's current language. Parameters are display values (names, times) — never
 * diagnoses, results or other clinical content.
 */
@Getter
@Setter
@Document("notifications")
@CompoundIndexes({
        @CompoundIndex(name = "recipient_time", def = "{'recipientUserId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "recipient_unread", def = "{'recipientUserId': 1, 'readAt': 1}")
})
public class Notification {
    public enum EmailStatus { NOT_SENT, PENDING, SENT, FAILED }

    @Id
    private String id;
    private String recipientUserId;
    /** Workspace the notification belongs to (staff); null for patient notifications. */
    private String organizationId;
    private String clinicId;
    private NotificationType type;
    private NotificationType.Category category;
    private Map<String, String> params;
    /** In-app route to open, e.g. /appointments?date=2026-12-01 */
    private String link;
    private Instant createdAt;
    private Instant readAt;
    private EmailStatus emailStatus = EmailStatus.NOT_SENT;
    private Instant emailSentAt;
    @Indexed(expireAfterSeconds = 0)
    private Instant expireAt;
}
