package com.smartclinic.notifications;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.EnumSet;
import java.util.Set;

/** Per-user email preferences. In-app notifications are always on. Document id = user id. */
@Getter
@Setter
@Document("notification_preferences")
public class NotificationPreference {
    @Id
    private String userId;
    private Set<NotificationType.Category> emailCategories =
            EnumSet.of(NotificationType.Category.APPOINTMENTS, NotificationType.Category.CLINICAL, NotificationType.Category.BILLING, NotificationType.Category.CHAT, NotificationType.Category.FOLLOWUP);
}
