package com.smartclinic.country;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CountryRegistryTest {
    final CountryRegistry registry = new CountryRegistry();

    @Test
    void egyptUsesPaymobFirstAndEmergencyNumber123() {
        var eg = registry.require("EG");
        assertThat(eg.currency()).isEqualTo("EGP");
        assertThat(eg.paymentProviders()).containsExactly("PAYMOB", "STRIPE");
        assertThat(eg.emergencyNumber()).isEqualTo("123");
    }

    @Test
    void everyProfileIsInternallyConsistent() {
        assertThat(registry.all()).hasSize(8);
        for (var p : registry.all()) {
            assertThat(Currency.getInstance(p.currency()).getDefaultFractionDigits()).as(p.code()).isEqualTo(p.currencyMinorDigits());
            assertThat(ZoneId.of(p.defaultTimezone())).isNotNull();
            assertThat(p.emergencyNumber()).matches("\\d{3,4}");
            assertThat(p.languages()).contains("ar", "en");
            assertThat(p.paymentProviders()).isNotEmpty();
        }
    }

    @Test
    void unknownCountriesAreRejected() {
        assertThatThrownBy(() -> registry.require("XX")).isInstanceOf(RuntimeException.class);
    }
}
