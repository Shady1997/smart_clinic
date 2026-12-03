package com.smartclinic.notifications;

/**
 * Each type has a category (for preferences), an optional email template, and whether the
 * recipient is staff. Staff emails use the generic "staff-update" template so that no patient
 * names or clinical details leave the system by email.
 */
public enum NotificationType {
    APPOINTMENT_CONFIRMED(Category.APPOINTMENTS, "appointment-booked"),
    APPOINTMENT_REMINDER(Category.APPOINTMENTS, "appointment-reminder"),
    APPOINTMENT_CANCELLED(Category.APPOINTMENTS, "appointment-cancelled"),
    APPOINTMENT_RESCHEDULED(Category.APPOINTMENTS, "appointment-rescheduled"),
    ONLINE_BOOKING_RECEIVED(Category.APPOINTMENTS, "staff-update"),
    ONLINE_BOOKING_CANCELLED(Category.APPOINTMENTS, "staff-update"),
    EXAM_RESULT_RECORDED(Category.CLINICAL, "staff-update"),
    CLINIC_CONNECTED(Category.ACCOUNT, null),
    PAYMENT_REFUNDED(Category.BILLING, "payment-refunded"),
    APPOINTMENT_PAYMENT_EXPIRED(Category.APPOINTMENTS, null),
    CHAT_REQUEST_RECEIVED(Category.CHAT, "staff-update"),
    CHAT_MESSAGE_RECEIVED(Category.CHAT, null),
    CHAT_REPLY_RECEIVED(Category.CHAT, "chat-reply"),
    CHAT_CLOSED(Category.CHAT, null),
    PRESCRIPTION_READY(Category.CLINICAL, "prescription-ready"),
    FOLLOWUP_STARTED(Category.FOLLOWUP, "followup-started"),
    FOLLOWUP_CHECKIN_DUE(Category.FOLLOWUP, "followup-checkin"),
    FOLLOWUP_REPLY(Category.FOLLOWUP, "followup-reply"),
    FOLLOWUP_ESCALATION(Category.FOLLOWUP, "staff-update"),
    SUBSCRIPTION_ACTIVATED(Category.BILLING, null),
    SUBSCRIPTION_RENEWAL_DUE(Category.BILLING, "staff-update"),
    SUBSCRIPTION_PAST_DUE(Category.BILLING, "staff-update"),
    SUBSCRIPTION_EXPIRED(Category.BILLING, "staff-update");

    public enum Category { APPOINTMENTS, CLINICAL, ACCOUNT, BILLING, CHAT, FOLLOWUP }

    private final Category category;
    private final String emailTemplate;

    NotificationType(Category category, String emailTemplate) {
        this.category = category;
        this.emailTemplate = emailTemplate;
    }

    public Category category() { return category; }
    public String emailTemplate() { return emailTemplate; }
}
