package com.smartclinic.notifications.whatsapp;

import java.util.List;

/** Sends an approved WhatsApp template message. Throws on failure so the job is retried. */
public interface WhatsAppSender {
    void sendTemplate(String toInternationalDigits, String template, String language, List<String> bodyValues);
}
