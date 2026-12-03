package com.smartclinic.notifications;

import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.notifications.email.EmailService;
import com.smartclinic.config.AppProperties;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;

/**
 * Sends the email for a notification (SC-137/SC-142). Retried by the job queue on SMTP failures;
 * marked FAILED after the last attempt. Skips if already sent, so a retried job doesn't send twice.
 */
@Component
public class NotificationEmailJob implements JobHandler {
    public static final String TYPE = "NOTIFICATION_EMAIL";

    private final NotificationRepository notifications;
    private final PlatformUserRepository users;
    private final EmailService email;
    private final MongoTemplate mongo;
    private final String baseUrl;

    public NotificationEmailJob(NotificationRepository notifications, PlatformUserRepository users, EmailService email,
                                MongoTemplate mongo, AppProperties props) {
        this.notifications = notifications;
        this.users = users;
        this.email = email;
        this.mongo = mongo;
        this.baseUrl = props.web().baseUrl();
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) {
        var n = notifications.findById(job.getPayload().get("notificationId")).orElse(null);
        if (n == null || n.getEmailStatus() == Notification.EmailStatus.SENT || n.getType().emailTemplate() == null) return;
        var user = users.findById(n.getRecipientUserId()).orElse(null);
        if (user == null || user.getStatus() != com.smartclinic.identity.domain.UserStatus.ACTIVE) {
            setStatus(n.getId(), Notification.EmailStatus.NOT_SENT);
            return;
        }
        var model = new HashMap<String, String>();
        if (n.getParams() != null) model.putAll(n.getParams());
        model.put("name", user.getDisplayName());
        if (model.containsKey("amount") && model.containsKey("currency")) {
            int digits = Integer.parseInt(model.getOrDefault("digits", "2"));
            var amount = java.math.BigDecimal.valueOf(Long.parseLong(model.get("amount")), digits);
            model.put("amountText", amount.toPlainString() + " " + model.get("currency"));
        }
        model.put("link", baseUrl + (n.getLink() == null ? "/" : n.getLink()));
        email.send(user.getEmail(), n.getType().emailTemplate(), user.getPreferredLanguage(), model);
        mongo.updateFirst(new Query(Criteria.where("_id").is(n.getId())),
                new Update().set("emailStatus", Notification.EmailStatus.SENT).set("emailSentAt", Instant.now()), Notification.class);
    }

    @Override
    public void onDead(BackgroundJob job) {
        setStatus(job.getPayload().get("notificationId"), Notification.EmailStatus.FAILED);
    }

    private void setStatus(String id, Notification.EmailStatus s) {
        mongo.updateFirst(new Query(Criteria.where("_id").is(id)), new Update().set("emailStatus", s), Notification.class);
    }
}
