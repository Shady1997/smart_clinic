package com.smartclinic.ai.provider;

import com.smartclinic.common.Json;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Internal provider: a self-hosted model behind an OpenAI-compatible /v1/chat/completions endpoint
 * (vLLM, Ollama, TGI, LM Studio …). Data stays in your own infrastructure.
 */
@Component
@ConditionalOnProperty(name = "app.ai.internal.enabled", havingValue = "true")
public class OpenAiCompatibleProvider implements AiModelProvider {
    private final AppProperties.Ai.Internal cfg;
    private final Duration timeout;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public OpenAiCompatibleProvider(AppProperties props, ObjectMapper mapper) {
        this.cfg = props.ai().internal();
        this.timeout = props.ai().timeout();
        this.mapper = mapper;
    }

    @Override public Location location() { return Location.INTERNAL; }
    @Override public String modelName() { return cfg.model(); }

    @Override
    public Completion complete(PromptSpec prompt, AiTask task, PatientContext context) {
        return chatCompletion(http, mapper, timeout, cfg.baseUrl(), cfg.apiKey(), cfg.model(), prompt, "Internal AI model");
    }

    /** POST {baseUrl}/v1/chat/completions — the API shared by OpenAI, Ollama, vLLM, LM Studio, TGI … */
    static Completion chatCompletion(HttpClient http, ObjectMapper mapper, Duration timeout, String baseUrl, String apiKey, String model,
                                     PromptSpec prompt, String what) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("temperature", 0.2);
            body.put("max_tokens", 2000);
            body.put("messages", List.of(Map.of("role", "system", "content", prompt.system()), Map.of("role", "user", "content", prompt.user())));
            var b = HttpRequest.newBuilder(URI.create(baseUrl.replaceAll("/$", "") + "/v1/chat/completions"))
                    .header("content-type", "application/json").timeout(timeout)
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            if (apiKey != null && !apiKey.isBlank()) b.header("Authorization", "Bearer " + apiKey);
            HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) throw new ProviderUnavailableException(what + " returned " + res.statusCode(), null);
            JsonNode n = mapper.readTree(res.body());
            return new Completion(Json.text(n.path("choices").path(0).path("message").path("content"), ""), Json.text(n.path("model"), model),
                    n.path("usage").path("prompt_tokens").asInt(), n.path("usage").path("completion_tokens").asInt());
        } catch (ProviderUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderUnavailableException(what + " not reachable", e);
        }
    }
}
