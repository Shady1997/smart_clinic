package com.smartclinic.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Text messages (a paid service: an SMS gateway account). Off by default.
 * provider: log (write to the API log — testing) | http (POST JSON {to, text, sender} with a bearer token to the
 * gateway's URL; most Egyptian and regional gateways offer such an API or a small adapter can translate).
 */
@ConfigurationProperties(prefix = "app.sms")
public record SmsProperties(boolean enabled, String provider, String url, String token, String sender) {
    public boolean on() { return enabled; }
    public boolean http() { return "http".equalsIgnoreCase(provider); }
}
