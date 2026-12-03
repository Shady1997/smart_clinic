package com.smartclinic.ai.service;

import com.smartclinic.ai.provider.AiModelProvider;
import com.smartclinic.ai.provider.AiModelProvider.Location;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;

import java.util.List;
import java.util.Optional;

/**
 * Hybrid routing (blueprint 7): internal model first (data stays in our infrastructure); an external
 * provider only when the organization allows it AND the patient consented to external AI processing,
 * and then always with de-identified context; the rule-based demo only as a last resort in development.
 * No AI at all without the organization enabling it and the patient's AI-processing consent.
 */
public final class AiRouter {
    public record Inputs(boolean orgAiEnabled, boolean orgAllowsExternal, boolean aiConsent, boolean externalConsent) {}
    public record Route(AiModelProvider provider, boolean deidentify) {}

    private AiRouter() {}

    public static Route route(List<AiModelProvider> providers, Inputs in) {
        if (!in.orgAiEnabled()) throw new BusinessException(ErrorCode.AI_DISABLED, "AI assistance is turned off for this organization.");
        if (!in.aiConsent()) {
            throw new BusinessException(ErrorCode.AI_CONSENT_REQUIRED, "The patient hasn't consented to AI assistance with their records.");
        }
        Optional<AiModelProvider> internal = find(providers, Location.INTERNAL);
        if (internal.isPresent()) return new Route(internal.get(), false);
        Optional<AiModelProvider> external = find(providers, Location.EXTERNAL);
        if (external.isPresent() && in.orgAllowsExternal() && in.externalConsent()) return new Route(external.get(), true);
        Optional<AiModelProvider> demo = find(providers, Location.DEMO);
        if (demo.isPresent()) return new Route(demo.get(), false);
        if (external.isPresent()) {
            throw new BusinessException(ErrorCode.AI_CONSENT_REQUIRED, !in.orgAllowsExternal()
                    ? "Only an external AI provider is configured, and your organization doesn't allow external AI."
                    : "Only an external AI provider is configured, and the patient hasn't consented to external AI processing.");
        }
        throw new BusinessException(ErrorCode.AI_UNAVAILABLE, "No AI model is configured.");
    }

    private static Optional<AiModelProvider> find(List<AiModelProvider> providers, Location l) {
        return providers.stream().filter(p -> p.location() == l).findFirst();
    }
}
