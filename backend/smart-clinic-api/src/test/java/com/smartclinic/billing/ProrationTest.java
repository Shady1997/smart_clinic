package com.smartclinic.billing;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ProrationTest {
    final Instant start = Instant.parse("2026-11-01T00:00:00Z");
    final Instant end = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void creditForUnusedTimeNeverExceedsPrice() {
        assertThat(Proration.credit(200000, start, end, Instant.parse("2026-11-16T00:00:00Z"))).isEqualTo(100000);
        assertThat(Proration.credit(200000, start, end, Instant.parse("2026-10-01T00:00:00Z"))).isEqualTo(200000);
        assertThat(Proration.credit(200000, start, end, Instant.parse("2026-12-02T00:00:00Z"))).isZero();
        assertThat(Proration.credit(100, start, end, Instant.parse("2026-11-01T00:00:01Z"))).isEqualTo(99); // rounded down
    }

    @Test
    void vatRoundsHalfUpAndZeroRateIsZero() {
        assertThat(Proration.vat(200000, new BigDecimal("14"))).isEqualTo(28000);
        assertThat(Proration.vat(1005, new BigDecimal("5"))).isEqualTo(50);      // 50.25 → 50
        assertThat(Proration.vat(1010, new BigDecimal("5"))).isEqualTo(51);      // 50.5 → 51
        assertThat(Proration.vat(5000, BigDecimal.ZERO)).isZero();
    }

    @Test
    void cyclesAddCalendarMonthsAndYears() {
        assertThat(Proration.addCycle(Instant.parse("2027-01-31T10:00:00Z"), PlanCatalog.Cycle.MONTHLY)).isEqualTo(Instant.parse("2027-02-28T10:00:00Z"));
        assertThat(Proration.addCycle(Instant.parse("2028-02-29T10:00:00Z"), PlanCatalog.Cycle.YEARLY)).isEqualTo(Instant.parse("2029-02-28T10:00:00Z"));
    }
}
