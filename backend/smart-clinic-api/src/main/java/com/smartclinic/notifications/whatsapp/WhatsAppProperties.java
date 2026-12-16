package com.smartclinic.notifications.whatsapp;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * WhatsApp Business (Meta Cloud API) settings — all from .env. provider "log" prints messages to the API log
 * instead of sending (for trying it out). Templates must be created and approved in Meta's WhatsApp Manager;
 * both take 4 body values: {{1}} patient name, {{2}} doctor, {{3}} clinic, {{4}} date and time.
 */
@ConfigurationProperties(prefix = "app.whatsapp")
public record WhatsAppProperties(boolean enabled, String provider, String phoneNumberId, String accessToken, String apiVersion,
                                 String confirmationTemplate, String reminderTemplate, String languageAr, String languageEn,
                                 String messageTemplate, String checkinTemplate, String webhookVerifyToken, String appSecret) {
    /** Template for clinic messages (automations): {{1}} clinic, {{2}} the clinic's text. */
    public String messageTemplate() { return blankTo(messageTemplate, "clinic_message"); }
    /** Follow-up check-in with three quick-reply buttons (Better / Same / Worse): {{1}} patient first name, {{2}} doctor. */
    public String checkinTemplate() { return blankTo(checkinTemplate, "followup_checkin"); }
    public boolean cloud() { return !"log".equalsIgnoreCase(provider); }
    public String version() { return apiVersion == null || apiVersion.isBlank() ? "v21.0" : apiVersion; }
    public String language(String lang) {
        return "en".equals(lang) ? blankTo(languageEn, "en") : blankTo(languageAr, "ar");
    }
    private static String blankTo(String v, String d) { return v == null || v.isBlank() ? d : v; }
}
