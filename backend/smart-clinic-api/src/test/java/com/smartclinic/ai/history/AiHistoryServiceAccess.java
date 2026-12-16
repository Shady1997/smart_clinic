package com.smartclinic.ai.history;

import com.smartclinic.ai.service.AiSuggestion;

import java.util.List;

/** Test access to package-private helpers. */
public final class AiHistoryServiceAccess {
    private AiHistoryServiceAccess() {}

    public static AiHistoryService.History summarize(List<AiSuggestion> list) { return AiHistoryService.summarize(30, list, id -> null); }
}
