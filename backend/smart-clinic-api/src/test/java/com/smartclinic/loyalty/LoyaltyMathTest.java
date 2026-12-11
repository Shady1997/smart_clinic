package com.smartclinic.loyalty;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LoyaltyMathTest {
    static LoyaltyTransaction tx(int points, String at, String expires) {
        var t = new LoyaltyTransaction();
        t.setPoints(points);
        t.setCreatedAt(Instant.parse(at));
        t.setExpiresAt(expires == null ? null : Instant.parse(expires));
        return t;
    }

    static LoyaltyProgram program() {
        var p = new LoyaltyProgram();
        p.setEnabled(true);
        p.setPointValueMinor(100);     // 1 point = 1 EGP
        p.setMinRedeemPoints(50);
        p.setMaxDiscountPercent(50);
        p.setAmountPerPointMinor(1000); // 1 point per 10 EGP
        return p;
    }

    @Test
    void oldestPointsAreUsedFirstAndExpiredOnesDisappear() {
        var history = List.of(
                tx(100, "2026-01-01T10:00:00Z", "2026-07-01T10:00:00Z"),
                tx(50, "2026-03-01T10:00:00Z", "2027-03-01T10:00:00Z"),
                tx(-80, "2026-04-01T10:00:00Z", null));
        // Before the first lot expires: 150 - 80 = 70
        assertThat(LoyaltyMath.balance(history, Instant.parse("2026-05-01T00:00:00Z"), null).points()).isEqualTo(70);
        // After: the 20 left of the first lot are gone, 50 remain
        assertThat(LoyaltyMath.balance(history, Instant.parse("2026-08-01T00:00:00Z"), null).points()).isEqualTo(50);
        var soon = LoyaltyMath.balance(history, Instant.parse("2026-05-01T00:00:00Z"), Instant.parse("2026-07-15T00:00:00Z"));
        assertThat(soon.expiringPoints()).isEqualTo(20);
    }

    @Test
    void discountIsCappedAndNeedsTheMinimum() {
        var p = program();
        assertThat(LoyaltyMath.quote(p, 500, 500, 30000)).isEqualTo(new LoyaltyMath.Quote(150, 15000)); // 50% of 300 EGP
        assertThat(LoyaltyMath.quote(p, 80, 80, 30000)).isEqualTo(new LoyaltyMath.Quote(80, 8000));
        assertThat(LoyaltyMath.quote(p, 40, 40, 30000).points()).isZero(); // below the minimum
        p.setEnabled(false);
        assertThat(LoyaltyMath.quote(p, 500, 500, 30000).points()).isZero();
    }

    @Test
    void pointsForPayments() {
        assertThat(LoyaltyMath.forPayment(program(), 25000)).isEqualTo(25);
        assertThat(LoyaltyMath.forPayment(program(), 999)).isZero();
    }
}
