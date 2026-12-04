package com.smartclinic.ai;

import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.ai.context.PatientContext.Source;
import com.smartclinic.ai.context.PatientContext.SourceType;
import com.smartclinic.ai.provider.OutputParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutputParserTest {
    final ObjectMapper mapper = tools.jackson.databind.json.JsonMapper.builder().build();
    final PatientContext ctx = new PatientContext("45 years", "female", "en", false, null, List.of(
            new Source("C", SourceType.CURRENT_VISIT, "v1", "current visit", "fever"),
            new Source("S1", SourceType.ALLERGY, "h1", "Allergy: penicillin", "Allergy: penicillin")));

    @Test
    void acceptsFencedJsonAndValidatesCitations() {
        String raw = """
                ```json
                {"summary": "Penicillin allergy [S1]. Diabetic [S9].",
                 "keyPoints": [{"text": "Penicillin allergy", "sources": ["S1"]}, {"text": "Smoker", "sources": ["S7"]}],
                 "gaps": ["No results"]}
                ```""";
        var p = OutputParser.parse(AiTask.HISTORY_SUMMARY, raw, ctx, mapper);
        assertThat(p.items()).hasSize(2);
        assertThat(p.items().get(0).unsupported()).isFalse();
        assertThat(p.items().get(1).unsupported()).isTrue();     // cites a source that doesn't exist
        assertThat(p.unknownRefs()).containsExactly("S7", "S9");
    }

    @Test
    void normalisesSuggestionsAndCapsCounts() {
        String raw = "{\"suggestions\": [{\"category\": \"weird\", \"testName\": \"CBC\", \"priority\": \"asap\", \"rationale\": \"fever [C]\"},"
                + "{\"testName\": \"\"}]}";
        var p = OutputParser.parse(AiTask.EXAM_SUGGESTIONS, raw, ctx, mapper);
        assertThat(p.items()).singleElement().satisfies(i -> {
            assertThat(i.category()).isEqualTo("OTHER");
            assertThat(i.priority()).isEqualTo("ROUTINE");
            assertThat(i.sources()).containsExactly("C");
        });
    }

    @Test
    void rejectsNonJson() {
        assertThatThrownBy(() -> OutputParser.parse(AiTask.HISTORY_SUMMARY, "I think the patient is fine.", ctx, mapper))
                .isInstanceOf(OutputParser.InvalidOutputException.class);
        assertThatThrownBy(() -> OutputParser.parse(AiTask.HISTORY_SUMMARY, "{\"keyPoints\": []}", ctx, mapper))
                .isInstanceOf(OutputParser.InvalidOutputException.class);
    }
}
