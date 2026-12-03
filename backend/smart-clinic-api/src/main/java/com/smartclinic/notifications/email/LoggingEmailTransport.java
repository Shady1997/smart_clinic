package com.smartclinic.notifications.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Development transport: prints the recipient, subject and first link instead of sending. */
@Component
@ConditionalOnProperty(name = "app.mail.transport", havingValue = "log")
public class LoggingEmailTransport implements EmailTransport {
    private static final Logger log = LoggerFactory.getLogger(LoggingEmailTransport.class);
    private static final Pattern LINK = Pattern.compile("https?://\\S+");

    @Override
    public void send(EmailMessage m) {
        Matcher link = LINK.matcher(m.text());
        log.info("[DEV EMAIL] to={} subject=\"{}\" link={}", m.to(), m.subject(), link.find() ? link.group() : "-");
    }
}
