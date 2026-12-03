package com.smartclinic.billing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExpiryWritePolicyTest {
    @Test
    void readsAreAlwaysAllowed() {
        assertThat(ExpiryWritePolicy.allowed("GET", "/api/v1/patients")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("HEAD", "/api/v1/visits/v1")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("OPTIONS", "/api/v1/anything")).isTrue();
    }

    @Test
    void finishingCommunicatingAndRenewingStayAllowed() {
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/visits/v1/finalize")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/prescriptions/p1/finalize")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/follow-ups/f1/messages")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/follow-ups/f1/escalations/e1/resolve")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/chat/sessions/s1/messages")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/appointments/a1/cancel")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/organizations/o1/subscription/checkout")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("PUT", "/api/v1/organizations/o1/settings")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/me/follow-ups/f1/questions")).isTrue();   // patients never blocked
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/auth/login")).isTrue();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/payments/webhooks/stripe")).isTrue();
    }

    @Test
    void newWorkIsPaused() {
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/patients")).isFalse();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/patients/p1/visits")).isFalse();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/patients/p1/documents")).isFalse();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/patients/p1/ai/summary")).isFalse();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/clinics/c1/members")).isFalse();
        assertThat(ExpiryWritePolicy.allowed("POST", "/api/v1/organizations/o1/clinics")).isFalse();
        assertThat(ExpiryWritePolicy.allowed("DELETE", "/api/v1/visits/v1")).isFalse();
    }
}
