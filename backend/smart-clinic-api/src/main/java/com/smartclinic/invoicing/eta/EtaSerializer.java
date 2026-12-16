package com.smartclinic.invoicing.eta;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * ETA canonical serialization (the SDK's "document serialization approach"): property names in upper case and
 * quoted, values quoted, each array item preceded by the array's name. The receipt UUID is the SHA-256 of this text
 * with the uuid field empty. Pure; unit-tested. Validate against ETA's pre-production system before going live.
 */
public final class EtaSerializer {
    private EtaSerializer() {}

    public static String serialize(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value);
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder sb, Object value) {
        if (value instanceof Map<?, ?> map) {
            for (var e : ((Map<String, Object>) map).entrySet()) {
                String name = "\"" + e.getKey().toUpperCase(java.util.Locale.ROOT) + "\"";
                if (e.getValue() instanceof List<?> list) {
                    sb.append(name);
                    for (Object item : list) {
                        sb.append(name);
                        write(sb, item);
                    }
                } else {
                    sb.append(name);
                    write(sb, e.getValue());
                }
            }
        } else {
            sb.append('"').append(scalar(value)).append('"');
        }
    }

    static String scalar(Object v) {
        if (v == null) return "";
        if (v instanceof BigDecimal d) return d.toPlainString();
        return String.valueOf(v);
    }

    public static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
