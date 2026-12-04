package com.smartclinic.billing;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** The shipped plans.json is consistent (prices for both cycles, yearly discount, limits grow with rank). */
class PlanCatalogTest {
    final PlanCatalog catalog = new PlanCatalog(tools.jackson.databind.json.JsonMapper.builder().build());

    PlanCatalogTest() throws Exception {}

    @Test
    void trialExistsButIsNotSold() {
        assertThat(catalog.require(PlanCatalog.TRIAL).selectable()).isFalse();
        assertThat(catalog.selectable()).extracting(PlanCatalog.Plan::code).containsExactly("SOLO", "CLINIC", "GROUP");
    }

    @Test
    void everySoldPlanHasBothCyclesInEgpAndUsdWithAYearlyDiscount() {
        for (var p : catalog.selectable()) {
            for (String cur : new String[]{"EGP", "USD"}) {
                long m = p.price(cur, PlanCatalog.Cycle.MONTHLY).orElseThrow();
                long y = p.price(cur, PlanCatalog.Cycle.YEARLY).orElseThrow();
                assertThat(y).as(p.code() + " " + cur).isLessThan(m * 12);
            }
        }
        var plans = catalog.selectable();
        for (int i = 1; i < plans.size(); i++) {
            assertThat(plans.get(i).limits().doctors()).isGreaterThanOrEqualTo(plans.get(i - 1).limits().doctors());
            assertThat(plans.get(i).limits().aiRequestsPerMonth()).isGreaterThan(plans.get(i - 1).limits().aiRequestsPerMonth());
        }
    }

    @Test
    void vatAndCurrencyFallback() {
        assertThat(catalog.vatRate("EG")).isEqualByComparingTo(new BigDecimal("14"));
        assertThat(catalog.vatRate("XX")).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(catalog.currencyFor(catalog.require("SOLO"), "SAR")).isEqualTo("USD");
        assertThat(catalog.currencyFor(catalog.require("SOLO"), "EGP")).isEqualTo("EGP");
    }
}
