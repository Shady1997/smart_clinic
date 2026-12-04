package com.smartclinic.ai.provider;

import com.smartclinic.common.Json;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** External provider: Anthropic Messages API. Receives only de-identified context (enforced by AiRouter). */
@Component
@ConditionalOnExpression("${app.ai.external.enabled:false} and !'${app.ai.external.provider:anthropic}'.equalsIgnoreCase('openai')")
public class AnthropicProvider implements AiModelProvider {
    private final AppProperties.Ai.External cfg;
    private final Duration timeout;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public AnthropicProvider(AppProperties props, ObjectMapper mapper) {
        this.cfg = props.ai().external();
        this.timeout = props.ai().timeout();
        this.mapper = mapper;
    }

    @Override public Location location() { return Location.EXTERNAL; }
    @Override public String modelName() { return cfg.effectiveModel(); }

    @Override
    public Completion complete(PromptSpec prompt, AiTask task, PatientContext context) {
        try {
            String body = mapper.writeValueAsString(Map.of(
                    "model", cfg.effectiveModel(), "max_tokens", 2000, "temperature", 0.2, "system", prompt.system(),
                    "messages", List.of(Map.of("role", "user", "content", prompt.user()))));
            HttpRequest req = HttpRequest.newBuilder(URI.create(cfg.effectiveBaseUrl() + "/v1/messages"))
                    .header("x-api-key", cfg.apiKey()).header("anthropic-version", "2023-06-01")
                    .header("content-type", "application/json").timeout(timeout)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) throw new ProviderUnavailableException("Anthropic returned " + res.statusCode(), null);
            JsonNode n = mapper.readTree(res.body());
            StringBuilder text = new StringBuilder();
            n.path("content").forEach(c -> { if ("text".equals(Json.text(c.path("type")))) text.append(Json.text(c.path("text"))); });
            return new Completion(text.toString(), Json.text(n.path("model"), cfg.effectiveModel()),
                    n.path("usage").path("input_tokens").asInt(), n.path("usage").path("output_tokens").asInt());
        } catch (ProviderUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderUnavailableException("External AI provider not reachable", e);
        }
    }
}
