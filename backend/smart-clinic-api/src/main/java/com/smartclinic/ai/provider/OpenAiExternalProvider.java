package com.smartclinic.ai.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * External provider: OpenAI (api.openai.com). A third-party service, so — exactly like Claude — it is used only when
 * the organization allows external AI and the patient consented, and it receives de-identified context only (AiRouter).
 */
@Component
@ConditionalOnExpression("${app.ai.external.enabled:false} and '${app.ai.external.provider:anthropic}'.equalsIgnoreCase('openai')")
public class OpenAiExternalProvider implements AiModelProvider {
    private final AppProperties.Ai.External cfg;
    private final Duration timeout;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public OpenAiExternalProvider(AppProperties props, ObjectMapper mapper) {
        this.cfg = props.ai().external();
        this.timeout = props.ai().timeout();
        this.mapper = mapper;
    }

    @Override public Location location() { return Location.EXTERNAL; }
    @Override public String modelName() { return cfg.effectiveModel(); }

    @Override
    public Completion complete(PromptSpec prompt, AiTask task, PatientContext context) {
        return OpenAiCompatibleProvider.chatCompletion(http, mapper, timeout, cfg.effectiveBaseUrl(), cfg.apiKey(), cfg.effectiveModel(),
                prompt, "OpenAI");
    }
}
