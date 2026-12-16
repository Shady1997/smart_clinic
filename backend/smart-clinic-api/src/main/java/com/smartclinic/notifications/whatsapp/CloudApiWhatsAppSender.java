package com.smartclinic.notifications.whatsapp;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/** Meta WhatsApp Cloud API: POST https://graph.facebook.com/{version}/{phone-number-id}/messages */
public class CloudApiWhatsAppSender implements WhatsAppSender {
    private final WhatsAppProperties props;
    private final RestClient http;

    public CloudApiWhatsAppSender(WhatsAppProperties props) {
        this(props, RestClient.builder().baseUrl("https://graph.facebook.com").build());
    }

    CloudApiWhatsAppSender(WhatsAppProperties props, RestClient http) {
        this.props = props;
        this.http = http;
    }

    @Override
    public void sendTemplate(String to, String template, String language, List<String> bodyValues) {
        sendTemplateWithButtons(to, template, language, bodyValues, List.of());
    }

    @Override
    public void sendTemplateWithButtons(String to, String template, String language, List<String> bodyValues, List<String> buttonPayloads) {
        if (props.phoneNumberId() == null || props.phoneNumberId().isBlank() || props.accessToken() == null || props.accessToken().isBlank()) {
            throw new IllegalStateException("WhatsApp is enabled but WHATSAPP_PHONE_NUMBER_ID / WHATSAPP_ACCESS_TOKEN are empty");
        }
        var parameters = bodyValues.stream().map(v -> Map.of("type", "text", "text", v == null || v.isBlank() ? "-" : v)).toList();
        var body = Map.of(
                "messaging_product", "whatsapp",
                "to", to,
                "type", "template",
                "template", Map.of(
                        "name", template,
                        "language", Map.of("code", language),
                        "components", components(parameters, buttonPayloads)));
        http.post().uri("/{v}/{id}/messages", props.version(), props.phoneNumberId())
                .header("Authorization", "Bearer " + props.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    static List<Object> components(List<?> bodyParameters, List<String> buttonPayloads) {
        List<Object> out = new java.util.ArrayList<>();
        out.add(Map.of("type", "body", "parameters", bodyParameters));
        for (int i = 0; i < buttonPayloads.size(); i++) {
            out.add(Map.of("type", "button", "sub_type", "quick_reply", "index", String.valueOf(i),
                    "parameters", List.of(Map.of("type", "payload", "payload", buttonPayloads.get(i)))));
        }
        return out;
    }
}
