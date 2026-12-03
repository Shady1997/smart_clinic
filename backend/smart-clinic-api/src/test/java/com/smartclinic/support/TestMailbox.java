package com.smartclinic.support;

import com.smartclinic.notifications.email.EmailMessage;
import com.smartclinic.notifications.email.EmailTransport;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * One mailbox for every integration-test context. Spring keeps several test contexts alive, and each runs a job
 * worker on the shared database, so an email may be sent by any context: they must all deliver here.
 */
public final class TestMailbox {
    public static final List<EmailMessage> OUTBOX = new CopyOnWriteArrayList<>();

    private TestMailbox() {}

    public static EmailMessage await(Predicate<EmailMessage> p) throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            var m = OUTBOX.stream().filter(p).findFirst();
            if (m.isPresent()) return m.get();
            Thread.sleep(500);
        }
        return null;
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        EmailTransport testMailboxTransport() { return OUTBOX::add; }
    }
}
