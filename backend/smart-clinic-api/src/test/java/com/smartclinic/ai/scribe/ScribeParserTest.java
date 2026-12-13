package com.smartclinic.ai.scribe;

import com.smartclinic.ai.provider.OutputParser;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScribeParserTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void keepsTheNoteDropsBadCodesAndCitations() {
        String raw = """
                ```json
                {"chiefComplaint": "Headache for 3 days [T]", "subjective": "Headache and mild fever.", "objective": "BP 118/76",
                 "assessment": "", "plan": "Rest",
                 "diagnoses": [{"description": "Tension-type headache", "icd10": "g44.2", "certainty": "PROVISIONAL"},
                               {"description": "Viral infection", "icd10": "not-a-code", "certainty": "DIFFERENTIAL"}],
                 "questions": ["Any vision changes?"], "medications": [{"genericName": "Paracetamol", "rationale": "pain"}], "gaps": []}
                ```""";
        ScribeResult r = ScribeParser.parse(raw, mapper, "id1", "m", false);
        assertThat(r.chiefComplaint()).isEqualTo("Headache for 3 days");
        assertThat(r.diagnoses()).hasSize(2);
        assertThat(r.diagnoses().get(0).icd10()).isEqualTo("G44.2");
        assertThat(r.diagnoses().get(1).icd10()).isNull();
        assertThat(r.diagnoses().get(1).certainty()).isEqualTo("DIFFERENTIAL");
        assertThat(r.medications().get(0).genericName()).isEqualTo("paracetamol");
    }

    @Test
    void rejectsAnEmptyOrBrokenAnswer() {
        assertThatThrownBy(() -> ScribeParser.parse("no json here", mapper, "i", "m", false)).isInstanceOf(OutputParser.InvalidOutputException.class);
        assertThatThrownBy(() -> ScribeParser.parse("{\"plan\": \"x\"}", mapper, "i", "m", false)).isInstanceOf(OutputParser.InvalidOutputException.class);
    }
}
