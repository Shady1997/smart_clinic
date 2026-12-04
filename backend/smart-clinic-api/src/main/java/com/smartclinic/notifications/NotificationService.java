package com.smartclinic.notifications;

import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.jobs.JobQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * Creates in-app notifications and, if the recipient wants email for that category, queues an
 * email job (retried by the job queue). Creating a notification never fails the business action
 * that triggered it: errors are logged and swallowed.
 */
@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final JobQueue jobs;
    private final MongoTemplate mongo;
    private final com.smartclinic.realtime.RealtimePublisher realtime;
    private final com.smartclinic.config.AppProperties.Notifications cfg;

    public NotificationService(NotificationRepository notifications, NotificationPreferenceRepository preferences,
                               JobQueue jobs, MongoTemplate mongo, com.smartclinic.realtime.RealtimePublisher realtime,
                               com.smartclinic.config.AppProperties props) {
        this.realtime = realtime;
        this.cfg = props.notifications() != null ? props.notifications()
                : new com.smartclinic.config.AppProperties.Notifications(24, true, null, 90);
        this.notifications = notifications;
        this.preferences = preferences;
        this.jobs = jobs;
        this.mongo = mongo;
    }

    public void notify(String recipientUserId, NotificationType type, String organizationId, String clinicId,
                       Map<String, String> params, String link) {
        if (recipientUserId == null) return;
        try {
            var n = new Notification();
            n.setRecipientUserId(recipientUserId);
            n.setOrganizationId(organizationId);
            n.setClinicId(clinicId);
            n.setType(type);
            n.setCategory(type.category());
            n.setParams(params);
            n.setLink(link);
            n.setCreatedAt(Instant.now());
            n.setExpireAt(Instant.now().plus(Duration.ofDays(cfg.retention())));
            boolean email = cfg.emailOn() && type.emailTemplate() != null && preference(recipientUserId).getEmailCategories().contains(type.category());
            n.setEmailStatus(email ? Notification.EmailStatus.PENDING : Notification.EmailStatus.NOT_SENT);
            n = notifications.insert(n);
            if (email) jobs.enqueue(NotificationEmailJob.TYPE, organizationId, clinicId, Map.of("notificationId", n.getId()));
            realtime.toUser(recipientUserId, "notifications", Map.of("event", "NOTIFICATION", "id", n.getId(), "type", type.name()));
        } catch (RuntimeException e) {
            log.error("Could not create notification type={} for user={}", type, recipientUserId, e);
        }
    }

    public PageResult<Notification> list(String userId, boolean unreadOnly, int page, int size) {
        var p = unreadOnly
                ? notifications.findByRecipientUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId, PageRequest.of(page, size))
                : notifications.findByRecipientUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
        return new PageResult<>(p.getContent(), page, size, p.getTotalElements());
    }

    public long unreadCount(String userId) {
        return notifications.countByRecipientUserIdAndReadAtIsNull(userId);
    }

    public Notification markRead(String userId, String id) {
        var n = notifications.findByIdAndRecipientUserId(id, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND, "Notification not found."));
        if (n.getReadAt() == null) {
            n.setReadAt(Instant.now());
            n = notifications.save(n);
        }
        return n;
    }

    public long markAllRead(String userId) {
        return mongo.updateMulti(new Query(Criteria.where("recipientUserId").is(userId).and("readAt").is(null)),
                new Update().set("readAt", Instant.now()), Notification.class).getModifiedCount();
    }

    public NotificationPreference preference(String userId) {
        return preferences.findById(userId).orElseGet(() -> {
            var p = new NotificationPreference();
            p.setUserId(userId);
            if (cfg.defaultEmailCategories() != null && !cfg.defaultEmailCategories().isEmpty()) {
                p.setEmailCategories(java.util.EnumSet.copyOf(cfg.defaultEmailCategories()));
            }
            return p;
        });
    }

    public NotificationPreference savePreference(String userId, Set<NotificationType.Category> emailCategories) {
        var p = preference(userId);
        p.setEmailCategories(emailCategories);
        return preferences.save(p);
    }
}
