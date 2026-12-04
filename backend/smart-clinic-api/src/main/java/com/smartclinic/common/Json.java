package com.smartclinic.common;

import tools.jackson.databind.JsonNode;

/**
 * Reads text from a JSON tree exactly like Jackson 2's asText(default) did, on any Jackson version:
 * missing or null → the default; numbers/booleans/strings → their text; objects/arrays → their JSON.
 * Used for provider responses and payment webhooks, where a missing field must never throw.
 */
public final class Json {
    private Json() {}

    public static String text(JsonNode n, String defaultValue) {
        if (n == null || n.isMissingNode() || n.isNull()) return defaultValue;
        return n.isValueNode() ? n.asString() : n.toString();
    }

    public static String text(JsonNode n) { return text(n, ""); }

    /** True for a JSON string value (Jackson 2's isTextual / Jackson 3's isString). */
    public static boolean isText(JsonNode n) {
        return n != null && n.getNodeType() == tools.jackson.databind.node.JsonNodeType.STRING;
    }
}
