package com.smartclinic.notifications.whatsapp;

import com.smartclinic.followup.FollowUpPlanRepository;
import com.smartclinic.followup.FollowUpService;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Meta WhatsApp Cloud API webhook: button presses on follow-up check-ins. Every POST must carry a valid
 * X-Hub-Signature-256 (HMAC-SHA256 of the body with WHATSAPP_APP_SECRET); the sender's number must be the patient's.
 */
@RestController
@RequestMapping("/api/v1/public/whatsapp/webhook")
public class WhatsAppWebhookController {
    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookController.class);
    private final WhatsAppProperties props;
    private final ObjectMapper mapper;
    private final FollowUpService followUps;
    private final FollowUpPlanRepository plans;
    private final PatientClinicLinkRepository links;
    private final com.smartclinic.tenancy.repo.ClinicRepository clinics;

    public WhatsAppWebhookController(WhatsAppProperties props, ObjectMapper mapper, FollowUpService followUps, FollowUpPlanRepository plans,
                                     PatientClinicLinkRepository links, com.smartclinic.tenancy.repo.ClinicRepository clinics) {
        this.props = props;
        this.mapper = mapper;
        this.followUps = followUps;
        this.plans = plans;
        this.links = links;
        this.clinics = clinics;
    }

    /** Meta's one-time check when the webhook is registered. */
    @GetMapping
    public ResponseEntity<String> verify(@RequestParam(name = "hub.mode", required = false) String mode,
                                         @RequestParam(name = "hub.verify_token", required = false) String token,
                                         @RequestParam(name = "hub.challenge", required = false) String challenge) {
        String expected = props == null ? null : props.webhookVerifyToken();
        if ("subscribe".equals(mode) && expected != null && !expected.isBlank() && MessageDigest.isEqual(expected.getBytes(), String.valueOf(token).getBytes())) {
            return ResponseEntity.ok(challenge);
        }
        return ResponseEntity.status(403).body("forbidden");
    }

    @PostMapping
    public ResponseEntity<Void> receive(@RequestBody String body, @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature) {
        if (!validSignature(body, signature, props == null ? null : props.appSecret())) return ResponseEntity.status(403).build();
        try {
            JsonNode root = mapper.readTree(body);
            for (JsonNode entry : root.path("entry")) for (JsonNode change : entry.path("changes")) {
                for (JsonNode msg : change.path("value").path("messages")) {
                    String from = msg.path("from").asString();
                    String payload = msg.path("button").path("payload").isMissingNode()
                            ? msg.path("interactive").path("button_reply").path("id").asString() : msg.path("button").path("payload").asString();
                    if (payload != null && payload.startsWith("fu|")) handleFollowUp(payload, from);
                }
            }
        } catch (RuntimeException e) {
            log.warn("WhatsApp webhook not understood: {}", e.getClass().getSimpleName());
        }
        return ResponseEntity.ok().build(); // always 200 so Meta doesn't retry what we can't use
    }

    private void handleFollowUp(String payload, String from) {
        String[] p = payload.split("\\|");
        if (p.length != 4) return;
        var plan = plans.findById(p[1]).orElse(null);
        if (plan == null) return;
        var link = links.findByClinicIdAndPatientIdAndStatus(plan.getClinicId(), plan.getPatientId(), "ACTIVE").orElse(null);
        String country = clinics.findById(plan.getClinicId()).map(c -> c.getCountryCode()).orElse("EG");
        var phone = link == null || link.getDemographics() == null ? java.util.Optional.<String>empty()
                : PhoneNumbers.international(link.getDemographics().getPhone(), country);
        if (phone.isEmpty() || !phone.get().replace("+", "").equals(from.replace("+", ""))) {
            log.warn("WhatsApp check-in reply from a number that isn't the patient's — ignored");
            return;
        }
        followUps.quickCheckIn(p[1], p[2], p[3]);
    }

    static boolean validSignature(String body, String header, String secret) {
        if (secret == null || secret.isBlank() || header == null || !header.startsWith("sha256=")) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
            byte[] given = HexFormat.of().parseHex(header.substring(7));
            return MessageDigest.isEqual(expected, given);
        } catch (Exception e) {
            return false;
        }
    }
}
