package com.smartclinic.notifications.email;

import com.smartclinic.config.AppProperties;
import jakarta.mail.internet.MimeMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/** SMTP delivery (any provider: SES SMTP, SendGrid, Mailgun, Postmark, or Mailpit locally). */
@Component
@ConditionalOnProperty(name = "app.mail.transport", havingValue = "smtp")
public class SmtpEmailTransport implements EmailTransport {
    private final JavaMailSender mail;
    private final String from;

    public SmtpEmailTransport(JavaMailSender mail, AppProperties props) {
        this.mail = mail;
        this.from = props.mail().from();
    }

    @Override
    public void send(EmailMessage m) {
        try {
            MimeMessage msg = mail.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, StandardCharsets.UTF_8.name());
            h.setFrom(from);
            h.setTo(m.to());
            h.setSubject(m.subject());
            h.setText(m.text(), m.html());
            msg.setHeader("Content-Language", m.language());
            mail.send(msg);
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException("Could not build email", e);
        }
    }
}
