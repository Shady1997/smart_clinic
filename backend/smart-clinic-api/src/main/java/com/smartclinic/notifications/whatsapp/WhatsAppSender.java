package com.smartclinic.notifications.whatsapp;

import java.util.List;

/** Sends an approved WhatsApp template message. Throws on failure so the job is retried. */
public interface WhatsAppSender {
    void sendTemplate(String toInternationalDigits, String template, String language, List<String> bodyValues);

    /**
     * A template with quick-reply buttons; each button gets a payload that comes back in the webhook when pressed
     * (button order as defined in the template). Default: plain template (senders that can't attach payloads).
     */
    default void sendTemplateWithButtons(String toInternationalDigits, String template, String language, List<String> bodyValues,
                                         List<String> buttonPayloads) {
        sendTemplate(toInternationalDigits, template, language, bodyValues);
    }
}
