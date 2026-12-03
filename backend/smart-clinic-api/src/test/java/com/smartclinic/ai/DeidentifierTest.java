package com.smartclinic.ai;

import com.smartclinic.ai.context.Deidentifier;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeidentifierTest {
    @Test
    void removesIdentifiersButKeepsClinicalValues() {
        String in = "Mona Ali (MRN-000123), ID 29001010101234, phone +20 100 123 4567, mona.ali@example.com, seen 2026-03-12 and 12/03/2026. "
                + "المريضة منى علي اتصلت من ٠١٠٠١٢٣٤٥٦٧. Hb 13.2 g/dL, BP 125/80, temp 38.5, 500 mg.";
        String out = Deidentifier.scrub(in, List.of("Mona Ali", "منى علي"));
        assertThat(out).doesNotContain("Mona", "Ali", "منى", "علي", "000123", "29001010101234", "4567", "example.com", "2026", "٠١٠٠");
        assertThat(out).contains("Hb 13.2 g/dL", "BP 125/80", "temp 38.5", "500 mg");
    }

    @Test
    void relativeDatesAndCappedAge() {
        Instant now = Instant.parse("2026-12-02T10:00:00Z");
        assertThat(Deidentifier.relative(Instant.parse("2026-12-01T10:00:00Z"), now)).isEqualTo("1 day ago");
        assertThat(Deidentifier.relative(Instant.parse("2026-09-02T10:00:00Z"), now)).isEqualTo("about 3 months ago");
        assertThat(Deidentifier.ageText(LocalDate.of(1930, 1, 1), LocalDate.of(2026, 12, 2))).isEqualTo("90+ years");
        assertThat(Deidentifier.ageText(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 12, 2))).isEqualTo("9 months");
    }
}
