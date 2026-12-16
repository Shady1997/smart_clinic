package com.smartclinic.integrations;

import java.util.Map;

/** An event for webhooks that isn't an automation trigger (e.g. a critical lab result). Data: IDs and codes only. */
public record WebhookEvent(String event, String organizationId, String clinicId, Map<String, String> data) {}
