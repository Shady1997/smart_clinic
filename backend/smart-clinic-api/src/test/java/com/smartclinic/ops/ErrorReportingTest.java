package com.smartclinic.ops;

import com.smartclinic.ops.errors.Scrubber;
import com.smartclinic.ops.errors.SentryDsn;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ErrorReportingTest {
    @Test
    void dsnBecomesTheStoreAddress() {
        var d = SentryDsn.parse("https://abc123@errors.example.com/7");
        assertThat(d.publicKey()).isEqualTo("abc123");
        assertThat(d.storeUri().toString()).isEqualTo("https://errors.example.com/api/7/store/");
        assertThat(SentryDsn.parse("http://k:secret@glitchtip:8000/sub/3").storeUri().toString()).isEqualTo("http://glitchtip:8000/sub/api/3/store/");
        assertThatThrownBy(() -> SentryDsn.parse("https://errors.example.com/7")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void personalDataIsRemovedFromMessages() {
        String msg = "E11000 duplicate key error dup key: { nationalIdHash: \"9f8e\" } for ahmed@example.com phone 01001234567 name محمد علي";
        String clean = Scrubber.clean(msg);
        assertThat(clean).doesNotContain("9f8e", "ahmed@example.com", "01001234567", "محمد").contains("E11000", "{…}", "[email]", "[number]", "[text]");
        assertThat(Scrubber.clean("x".repeat(500))).hasSize(301);
    }
}
