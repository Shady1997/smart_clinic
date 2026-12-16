package com.smartclinic.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Sends one SMS through the configured gateway, or logs it (provider=log). Throws on failure so the job retries. */
@Component
public class SmsSender {
    private static final Logger log = LoggerFactory.getLogger(SmsSender.class);
    private final SmsProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public SmsSender(SmsProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
    }

    public boolean enabled() { return props != null && props.on(); }

    public void send(String to, String text) throws Exception {
        if (!enabled()) return;
        if (!props.http()) {
            log.info("SMS (provider=log, not sent) to=…{} chars={}", to.length() > 4 ? to.substring(to.length() - 4) : to, text.length());
            return;
        }
        String body = mapper.writeValueAsString(Map.of("to", to, "text", text, "sender", props.sender() == null ? "" : props.sender()));
        var req = HttpRequest.newBuilder(URI.create(props.url())).timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + props.token())
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var res = http.send(req, HttpResponse.BodyHandlers.discarding());
        if (res.statusCode() >= 300) throw new IllegalStateException("SMS gateway answered " + res.statusCode());
    }
}
