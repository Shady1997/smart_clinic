package com.smartclinic.ai.provider;

import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;

public interface AiModelProvider {
    /** INTERNAL runs in our infrastructure; EXTERNAL is a third-party service; DEMO is rule-based (no model). */
    enum Location { INTERNAL, EXTERNAL, DEMO }

    Location location();

    String modelName();

    Completion complete(PromptSpec prompt, AiTask task, PatientContext context);

    record Completion(String text, String model, Integer inputTokens, Integer outputTokens) {}

    class ProviderUnavailableException extends RuntimeException {
        public ProviderUnavailableException(String m, Throwable c) { super(m, c); }
    }
}
