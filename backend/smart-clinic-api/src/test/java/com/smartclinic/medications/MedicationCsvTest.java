package com.smartclinic.medications;

import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;

class MedicationCsvTest {
    @Test
    void parsesQuotedCsvAndIngredientSpecs() throws Exception {
        var rows = MedicationCsv.parse(new StringReader("a,b\n\"x, y\",\"he said \"\"hi\"\"\"\r\nlast,row"));
        assertThat(rows).hasSize(3);
        assertThat(rows.get(1)).containsExactly("x, y", "he said \"hi\"");
        assertThat(rows.get(2)).containsExactly("last", "row");

        var ings = MedicationCsv.ingredients("Amoxicillin:875 mg:Penicillins|beta-lactams;Clavulanic Acid:125 mg:");
        assertThat(ings).hasSize(2);
        assertThat(ings.get(0).getName()).isEqualTo("amoxicillin");
        assertThat(ings.get(0).getClasses()).containsExactly("penicillins", "beta-lactams");
        assertThat(ings.get(1).getName()).isEqualTo("clavulanic acid");
        assertThat(MedicationCsv.term("class:NSAIDs")).isEqualTo("class:nsaids");
    }
}
