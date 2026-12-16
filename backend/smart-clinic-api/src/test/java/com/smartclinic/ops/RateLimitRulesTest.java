package com.smartclinic.ops;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitRulesTest {
    @Test
    void onlyPublicEndpointsAreLimited() {
        assertThat(RateLimitRules.bucket("/api/v1/auth/login")).isEqualTo("auth");
        assertThat(RateLimitRules.bucket("/api/v1/auth/register")).isEqualTo("auth");
        assertThat(RateLimitRules.bucket("/api/v1/invitations/preview")).isEqualTo("auth");
        assertThat(RateLimitRules.bucket("/api/v1/public/client-errors")).isEqualTo("client");
        assertThat(RateLimitRules.bucket("/api/v1/payments/webhooks/stripe")).isEqualTo("webhook");
        assertThat(RateLimitRules.bucket("/api/v1/auth/me")).isNull();
        assertThat(RateLimitRules.bucket("/api/v1/patients")).isNull();
    }
}
