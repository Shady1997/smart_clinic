package com.smartclinic.realtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where live updates (chat, notifications, calls) are routed.
 * <ul>
 *   <li>{@code broker=simple} (default): in memory. Fine for ONE copy of the API (Docker Compose).</li>
 *   <li>{@code broker=relay}: RabbitMQ with its STOMP plugin (open source, MPL 2.0). Needed when several copies
 *       of the API run (Kubernetes): a message sent by one copy reaches users connected to any other copy.</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "app.realtime")
public record RealtimeProperties(String broker, String relayHost, int relayPort, String relayLogin,
                                 String relayPasscode, String relayVirtualHost) {
    public boolean relay() { return "relay".equalsIgnoreCase(broker); }
}
