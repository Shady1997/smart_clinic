package com.smartclinic.audit.chain;

import com.smartclinic.audit.AuditEvent;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Stable SHA-256 fingerprints of audit events and chain links. Pure; unit-tested. */
public final class AuditFingerprint {
    public static final String GENESIS = "0".repeat(64);

    private AuditFingerprint() {}

    public static String event(AuditEvent e) {
        StringBuilder sb = new StringBuilder();
        field(sb, "id", e.getId());
        field(sb, "at", e.getOccurredAt() == null ? null : String.valueOf(e.getOccurredAt().toEpochMilli()));
        field(sb, "actor", e.getActorId());
        field(sb, "org", e.getOrganizationId());
        field(sb, "clinic", e.getClinicId());
        field(sb, "action", e.getAction());
        field(sb, "type", e.getResourceType());
        field(sb, "res", e.getResourceId());
        field(sb, "outcome", e.getOutcome() == null ? null : e.getOutcome().name());
        field(sb, "req", e.getRequestId());
        field(sb, "ip", e.getIpAddress());
        field(sb, "details", canonical(e.getDetails()));
        return sha256(sb.toString());
    }

    public static String link(String prevHash, long seq, String eventHash) {
        return sha256(prevHash + "|" + seq + "|" + eventHash);
    }

    /** Same text for the same content, whatever the map order or number type (Integer vs Long after a round trip). */
    static String canonical(Object v) {
        if (v == null) return "null";
        if (v instanceof Map<?, ?> m) {
            var sorted = new TreeMap<String, Object>();
            m.forEach((k, val) -> sorted.put(String.valueOf(k), val));
            StringBuilder sb = new StringBuilder("{");
            sorted.forEach((k, val) -> sb.append(k).append('=').append(canonical(val)).append(';'));
            return sb.append('}').toString();
        }
        if (v instanceof Collection<?> c) {
            StringBuilder sb = new StringBuilder("[");
            c.forEach(x -> sb.append(canonical(x)).append(';'));
            return sb.append(']').toString();
        }
        if (v instanceof Number n) {
            double d = n.doubleValue();
            return d == Math.rint(d) && !Double.isInfinite(d) ? String.valueOf((long) d) : String.valueOf(d);
        }
        if (v instanceof Date d) return String.valueOf(d.getTime());
        if (v instanceof java.time.Instant i) return String.valueOf(i.toEpochMilli());
        return v.toString();
    }

    private static void field(StringBuilder sb, String name, String value) {
        sb.append(name).append(':').append(value == null ? "\u0000" : value.replace("\n", "\\n")).append('\n');
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
