package com.smartclinic.notifications.email;

/**
 * Delivers a rendered email. Exactly one implementation is active, chosen by app.mail.transport.
 * If none is configured the application refuses to start, so production can't silently drop emails.
 */
public interface EmailTransport {
    void send(EmailMessage message);
}
