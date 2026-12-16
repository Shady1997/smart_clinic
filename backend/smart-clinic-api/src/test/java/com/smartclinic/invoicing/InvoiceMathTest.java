package com.smartclinic.invoicing;

import com.smartclinic.invoicing.eta.EtaSerializer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceMathTest {
    private PatientInvoice.Line line(long unit, int qty, long discount, int tax) {
        var l = new PatientInvoice.Line();
        l.setUnitPriceMinor(unit);
        l.setQuantity(qty);
        l.setDiscountMinor(discount);
        l.setTaxRatePercent(tax);
        return l;
    }

    @Test
    void vatIsOnThePriceAfterDiscountRoundedHalfUp() {
        var l = line(333, 1, 0, 14);
        InvoiceMath.line(l);
        assertThat(l.getTaxMinor()).isEqualTo(47);    // 46.62 → 47
        assertThat(l.getTotalMinor()).isEqualTo(380);
        var d = line(1000, 1, 5000, 14);               // discount larger than the line is capped
        InvoiceMath.line(d);
        assertThat(d.getDiscountMinor()).isEqualTo(1000);
        assertThat(d.getTotalMinor()).isZero();
    }

    @Test
    void instalmentsAddUpAndPaymentsCoverTheEarliestFirst() {
        var plan = InvoiceMath.plan(10_000, 3, LocalDate.of(2026, 1, 31));
        assertThat(plan).extracting(PatientInvoice.Instalment::getAmountMinor).containsExactly(3333L, 3333L, 3334L);
        assertThat(plan.get(1).getDueDate()).isEqualTo(LocalDate.of(2026, 2, 28));
        InvoiceMath.allocate(plan, 4000);
        assertThat(plan).extracting(PatientInvoice.Instalment::getPaidMinor).containsExactly(3333L, 667L, 0L);
        var inv = new PatientInvoice();
        inv.getLines().add(line(10_000, 1, 0, 0));
        inv.setInstalments(plan);
        InvoiceMath.totals(inv);
        assertThat(InvoiceMath.dueBy(inv, LocalDate.of(2026, 2, 28))).isEqualTo(6666);
    }

    @Test
    void etaSerializationUpperCasesNamesAndRepeatsArrayNames() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("a", "x");
        m.put("items", List.of(Map.of("q", new BigDecimal("1.50")), Map.of("q", new BigDecimal("2.00"))));
        assertThat(EtaSerializer.serialize(m)).isEqualTo("\"A\"\"x\"\"ITEMS\"\"ITEMS\"\"Q\"\"1.50\"\"ITEMS\"\"Q\"\"2.00\"");
        assertThat(EtaSerializer.sha256("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
