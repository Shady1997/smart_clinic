package com.smartclinic.audit;

import com.smartclinic.audit.chain.AuditFingerprint;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuditFingerprintTest {
    private AuditEvent e(Map<String, Object> details) {
        var e = new AuditEvent();
        e.setId("abc");
        e.setOccurredAt(Instant.ofEpochMilli(1_700_000_000_123L));
        e.setAction("PATIENT_VIEWED");
        e.setOutcome(AuditOutcome.SUCCESS);
        e.setDetails(details);
        return e;
    }

    @Test
    void sameContentGivesTheSameFingerprintWhateverTheMapOrderOrNumberType() {
        var one = new LinkedHashMap<String, Object>(); one.put("a", 1); one.put("b", "x");
        var two = new LinkedHashMap<String, Object>(); two.put("b", "x"); two.put("a", 1L);
        assertThat(AuditFingerprint.event(e(one))).isEqualTo(AuditFingerprint.event(e(two)));
    }

    @Test
    void anyChangeChangesTheFingerprint() {
        String base = AuditFingerprint.event(e(Map.of("a", 1)));
        assertThat(AuditFingerprint.event(e(Map.of("a", 2)))).isNotEqualTo(base);
        var other = e(Map.of("a", 1)); other.setActorId("u2");
        assertThat(AuditFingerprint.event(other)).isNotEqualTo(base);
        assertThat(AuditFingerprint.link(AuditFingerprint.GENESIS, 1, base)).hasSize(64)
                .isNotEqualTo(AuditFingerprint.link(AuditFingerprint.GENESIS, 2, base));
    }
}
