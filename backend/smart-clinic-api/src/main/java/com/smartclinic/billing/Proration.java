package com.smartclinic.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/** Money maths for plan changes. Pure and unit-tested. */
public final class Proration {
    private Proration() {}

    /** Unused value of the current period: price × remaining / total, rounded down (never over-credit). */
    public static long credit(long periodPriceMinor, Instant start, Instant end, Instant now) {
        if (now.isBefore(start)) return periodPriceMinor;
        if (!now.isBefore(end)) return 0;
        long total = Duration.between(start, end).getSeconds();
        long remaining = Duration.between(now, end).getSeconds();
        return BigDecimal.valueOf(periodPriceMinor).multiply(BigDecimal.valueOf(remaining))
                .divide(BigDecimal.valueOf(total), 0, RoundingMode.FLOOR).longValue();
    }

    /** VAT on a VAT-exclusive amount, rounded half-up to the minor unit. */
    public static long vat(long subtotalMinor, BigDecimal ratePercent) {
        if (ratePercent == null || ratePercent.signum() == 0) return 0;
        return BigDecimal.valueOf(subtotalMinor).multiply(ratePercent).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValue();
    }

    public static Instant addCycle(Instant from, PlanCatalog.Cycle cycle) {
        var z = from.atZone(java.time.ZoneOffset.UTC);
        return (cycle == PlanCatalog.Cycle.YEARLY ? z.plusYears(1) : z.plusMonths(1)).toInstant();
    }
}
