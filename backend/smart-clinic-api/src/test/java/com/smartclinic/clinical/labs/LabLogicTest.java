package com.smartclinic.clinical.labs;

import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.domain.ExamOrder.ResultValue;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LabLogicTest {
    private static ResultValue v(String name, String value, String unit) {
        var r = new ResultValue();
        r.setName(name);
        r.setValue(value);
        r.setUnit(unit);
        return r;
    }

    @Test
    void criticalLimitsMatchNamesAndUnits() {
        var limits = CriticalResultService.starter().getLimits();
        assertThat(CriticalResultService.evaluate(limits, List.of(v("K+", "6.9", "mmol/L")))).singleElement().asString().contains("critical > 6.2");
        assertThat(CriticalResultService.evaluate(limits, List.of(v("Potassium", "٢٫٥", "mmol/l")))).singleElement().asString().contains("< 2.8");
        assertThat(CriticalResultService.evaluate(limits, List.of(v("Glucose", "30", "mg/dL")))).hasSize(1);
        assertThat(CriticalResultService.evaluate(limits, List.of(v("Glucose", "30", "mmol/L")))).hasSize(1);  // > 25 mmol/L
        assertThat(CriticalResultService.evaluate(limits, List.of(v("Glucose", "5", "mmol/L")))).isEmpty();
        assertThat(CriticalResultService.evaluate(limits, List.of(v("Hb", "6.5", "g/dL"), v("PLT", "15", "10^3/µL")))).hasSize(2);
        assertThat(CriticalResultService.evaluate(limits, List.of(v("Hb", "65", "g/L")))).isEmpty(); // other unit: not compared
        assertThat(CriticalResultService.evaluate(limits, List.of(v("K+", "haemolysed", "mmol/L")))).isEmpty();
    }

    @Test
    void trendsGroupByTestAndUnit() {
        var a = new ExamOrder();
        a.setId("a");
        a.setResultedAt(Instant.parse("2026-01-01T08:00:00Z"));
        a.setResultValues(List.of(v("HbA1c", "8.1", "%"), v("Urine", "clear", null)));
        var b = new ExamOrder();
        b.setId("b");
        b.setResultedAt(Instant.parse("2026-04-01T08:00:00Z"));
        b.setResultValues(List.of(v("hba1c", "7.2", "%")));
        var series = LabTrendService.build(List.of(b, a));
        assertThat(series).hasSize(1);
        assertThat(series.getFirst().points()).hasSize(2);
        assertThat(series.getFirst().latest().value()).isEqualTo(7.2);
        assertThat(series.getFirst().change()).isEqualTo(-0.9);
    }
}
