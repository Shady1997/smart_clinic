package com.smartclinic.chat.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/** ICE servers for video calls (from .env). TURN uses coturn's shared-secret ("use-auth-secret") credentials. */
@ConfigurationProperties(prefix = "app.calls")
public record CallProperties(String stunUrls, String turnUrls, String turnSecret, Duration turnTtl) {
    public List<String> stun() { return split(stunUrls); }
    public List<String> turn() { return split(turnUrls); }
    public Duration ttl() { return turnTtl == null ? Duration.ofHours(6) : turnTtl; }
    private static List<String> split(String s) {
        return s == null ? List.of() : Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }
}
