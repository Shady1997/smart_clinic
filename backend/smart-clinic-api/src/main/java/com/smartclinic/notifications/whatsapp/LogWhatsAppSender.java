package com.smartclinic.notifications.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** Development: writes the message to the log instead of sending it. Only the last 3 digits of the number are shown. */
public class LogWhatsAppSender implements WhatsAppSender {
    private static final Logger log = LoggerFactory.getLogger(LogWhatsAppSender.class);

    @Override
    public void sendTemplate(String to, String template, String language, List<String> bodyValues) {
        String masked = to.length() <= 3 ? "***" : "***" + to.substring(to.length() - 3);
        log.info("WhatsApp (log only) to {} template={} lang={} values={}", masked, template, language, bodyValues.size());
    }
}
