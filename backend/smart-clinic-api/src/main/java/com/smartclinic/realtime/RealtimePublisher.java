package com.smartclinic.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Pushes small events to one user's queues. Payloads are ids and display data only; the client
 * re-fetches through the API (which re-checks permissions) for anything sensitive.
 * Delivery is best effort — the database is the source of truth and clients refetch on reconnect.
 */
@Component
public class RealtimePublisher {
    private static final Logger log = LoggerFactory.getLogger(RealtimePublisher.class);
    private final SimpMessagingTemplate template;

    public RealtimePublisher(SimpMessagingTemplate template) { this.template = template; }

    public void toUser(String userId, String queue, Map<String, Object> payload) {
        if (userId == null) return;
        try {
            template.convertAndSendToUser(userId, "/queue/" + queue, payload);
        } catch (RuntimeException e) {
            log.debug("Realtime push to {} failed: {}", userId, e.getMessage());
        }
    }
}
