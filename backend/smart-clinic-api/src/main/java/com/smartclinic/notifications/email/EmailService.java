package com.smartclinic.notifications.email;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Renders bilingual emails from message bundles (i18n/messages[_ar].properties) and hands them to the
 * active transport. Each template declares the model keys it uses, in placeholder order ({0}, {1}, ...).
 * Model values are HTML-escaped. Templates for staff never include patient names or clinical details.
 */
@Service
public class EmailService {
    /** Placeholder order per template. "link" is always rendered as the call-to-action button. */
    static final Map<String, List<String>> TEMPLATES = Map.ofEntries(
            Map.entry("verify-email", List.of("name")),
            Map.entry("reset-password", List.of("name")),
            Map.entry("clinic-invitation", List.of("clinic")),
            Map.entry("appointment-booked", List.of("name", "doctor", "clinic", "when")),
            Map.entry("appointment-reminder", List.of("name", "doctor", "clinic", "when")),
            Map.entry("appointment-cancelled", List.of("name", "doctor", "clinic", "when")),
            Map.entry("appointment-rescheduled", List.of("name", "doctor", "clinic", "when")),
            Map.entry("staff-update", List.of("name")),
            Map.entry("payment-refunded", List.of("name", "amountText", "clinic")),
            Map.entry("chat-reply", List.of("name", "doctor")),
            Map.entry("prescription-ready", List.of("name", "doctor", "clinic")),
            Map.entry("followup-started", List.of("name", "doctor")),
            Map.entry("followup-checkin", List.of("name", "doctor")),
            Map.entry("followup-reply", List.of("name", "doctor")),
            Map.entry("clinic-message", List.of("clinic", "text")));

    private final MessageSource messages;
    private final EmailTransport transport;

    public EmailService(MessageSource messages, EmailTransport transport) {
        this.messages = messages;
        this.transport = transport;
    }

    public void send(String to, String template, String language, Map<String, String> model) {
        transport.send(render(to, template, language, model));
    }

    EmailMessage render(String to, String template, String language, Map<String, String> model) {
        List<String> keys = TEMPLATES.get(template);
        if (keys == null) throw new IllegalArgumentException("Unknown email template " + template);
        Locale locale = "ar".equals(language) ? Locale.forLanguageTag("ar") : Locale.ENGLISH;
        Object[] plain = keys.stream().map(k -> model.getOrDefault(k, "")).toArray();
        Object[] escaped = keys.stream().map(k -> HtmlUtils.htmlEscape(model.getOrDefault(k, ""))).toArray();

        String subject = messages.getMessage("email." + template + ".subject", plain, locale);
        String body = messages.getMessage("email." + template + ".body", plain, locale);
        String bodyHtml = messages.getMessage("email." + template + ".body", escaped, locale);
        String action = messages.getMessage("email." + template + ".action", null, locale);
        String footer = messages.getMessage("email.footer", null, locale);
        String link = model.get("link");

        String text = body + (link != null ? "\n\n" + action + ": " + link : "") + "\n\n" + footer;
        boolean rtl = locale.getLanguage().equals("ar");
        String html = """
                <!doctype html><html lang="%s" dir="%s"><body style="margin:0;background:#f2f5f4;font-family:Tahoma,Arial,sans-serif;color:#14232b">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"><tr><td align="center" style="padding:24px">
                <table role="presentation" width="560" cellpadding="0" cellspacing="0" style="max-width:560px;background:#ffffff;border-radius:10px;overflow:hidden">
                <tr><td style="background:#0d3a40;color:#e6f2f0;padding:16px 24px;font-weight:bold;font-size:18px">Smart Clinic</td></tr>
                <tr><td style="padding:24px;font-size:15px;line-height:1.7;text-align:%s">%s%s</td></tr>
                <tr><td style="padding:0 24px 24px;font-size:12px;color:#52636b;text-align:%s">%s</td></tr>
                </table></td></tr></table></body></html>""".formatted(
                rtl ? "ar" : "en", rtl ? "rtl" : "ltr", rtl ? "right" : "left",
                bodyHtml.replace("\n", "<br>"),
                link == null ? "" : "<p style=\"margin-top:24px\"><a href=\"" + HtmlUtils.htmlEscape(link)
                        + "\" style=\"background:#0b6b66;color:#ffffff;text-decoration:none;padding:10px 18px;border-radius:6px;display:inline-block\">"
                        + HtmlUtils.htmlEscape(action) + "</a></p>",
                rtl ? "right" : "left", HtmlUtils.htmlEscape(footer));
        return new EmailMessage(to, subject, text, html, locale.getLanguage());
    }
}
