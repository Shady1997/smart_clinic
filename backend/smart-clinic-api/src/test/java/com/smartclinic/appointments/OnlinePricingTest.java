package com.smartclinic.appointments;

import com.smartclinic.appointments.service.OnlinePricing;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OnlinePricingTest {
    @Test
    void discountIsAppliedAndRoundedToTheSmallestUnit() {
        assertThat(OnlinePricing.price(30000, 10)).isEqualTo(27000);      // 300.00 EGP − 10 % = 270.00
        assertThat(OnlinePricing.price(2505, 10)).isEqualTo(2254);        // 25.05 − 2.51 (2.505 rounded half up)
        assertThat(OnlinePricing.saving(30000, 15)).isEqualTo(4500);
    }

    @Test
    void noFeeNoDiscountAndLimitsAreEnforced() {
        assertThat(OnlinePricing.price(30000, 0)).isEqualTo(30000);
        assertThat(OnlinePricing.price(0, 20)).isZero();
        assertThat(OnlinePricing.price(30000, 90)).isEqualTo(15000);      // capped at 50 %
        assertThat(OnlinePricing.price(30000, -5)).isEqualTo(30000);
    }
}
