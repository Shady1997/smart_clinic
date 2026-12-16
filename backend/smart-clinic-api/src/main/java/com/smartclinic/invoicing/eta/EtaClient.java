package com.smartclinic.invoicing.eta;

import com.smartclinic.invoicing.BillingSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Sends e-receipts to ETA (provider=api) or writes them to the log (provider=log, the default for testing). */
@Component
public class EtaClient {
    private static final Logger log = LoggerFactory.getLogger(EtaClient.class);

    public record Result(boolean accepted, String submissionId, String error) {}

    private final EtaProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public EtaClient(EtaProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
    }

    public Result submit(BillingSettings s, String clientSecret, Map<String, Object> receipt) throws Exception {
        String body = mapper.writeValueAsString(Map.of("receipts", List.of(receipt)));
        if (!props.live()) {
            log.info("ETA e-receipt (provider=log, not sent): {}", body);
            return new Result(true, "log-only", null);
        }
        String token = token(s, clientSecret);
        var req = HttpRequest.newBuilder(URI.create(props.apiBase() + "/api/v1/receiptsubmissions"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() >= 500) throw new IllegalStateException("ETA answered " + res.statusCode());
        JsonNode json = mapper.readTree(res.body());
        String submissionId = (json.path("submissionId").isMissingNode() ? null : json.path("submissionId").asString());
        JsonNode rejected = json.path("rejectedDocuments");
        if (rejected.isArray() && !rejected.isEmpty()) {
            return new Result(false, submissionId, rejected.get(0).path("error").toString());
        }
        if (res.statusCode() >= 300) return new Result(false, submissionId, "ETA answered " + res.statusCode());
        return new Result(true, submissionId, null);
    }

    private String token(BillingSettings s, String clientSecret) throws Exception {
        String form = "grant_type=client_credentials&client_id=" + enc(s.getEtaClientId()) + "&client_secret=" + enc(clientSecret);
        var req = HttpRequest.newBuilder(URI.create(props.idBase() + "/connect/token"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("posserial", nz(s.getEtaPosSerial()))
                .header("pososversion", nz(s.getEtaPosOsVersion()))
                .header("posmodelframework", nz(s.getEtaPosModel()))
                .header("presharedkey", "")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        var res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("ETA sign-in failed (" + res.statusCode() + ")");
        return mapper.readTree(res.body()).path("access_token").asString();
    }

    private static String enc(String s) { return URLEncoder.encode(nz(s), StandardCharsets.UTF_8); }
    private static String nz(String s) { return s == null ? "" : s; }
}
