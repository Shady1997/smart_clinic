package com.smartclinic.ai;

import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.ai.context.PatientContext.Source;
import com.smartclinic.ai.context.PatientContext.SourceType;
import com.smartclinic.ai.provider.DemoRuleProvider;
import com.smartclinic.ai.provider.OutputParser;
import com.smartclinic.ai.provider.PromptLibrary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The demo assistant's output passes the same parser and citation checks as a real model's. */
class DemoRuleProviderTest {
    final ObjectMapper mapper = tools.jackson.databind.json.JsonMapper.builder().build();
    final DemoRuleProvider demo = new DemoRuleProvider(mapper, null);

    PatientContext ctx(String current, String language, Source... extra) {
        List<Source> s = new ArrayList<>(List.of(new Source("C", SourceType.CURRENT_VISIT, "v", "current visit", current)));
        s.addAll(List.of(extra));
        return new PatientContext("40 years", "male", language, false, null, s);
    }

    List<String> items(AiTask task, PatientContext c) {
        var out = demo.complete(PromptLibrary.build(task, c), task, c);
        var parsed = OutputParser.parse(task, out.text(), c, mapper);
        assertThat(parsed.unknownRefs()).isEmpty();
        assertThat(parsed.items()).noneMatch(OutputParser.Item::unsupported);
        return parsed.items().stream().map(OutputParser.Item::text).toList();
    }

    @Test
    void chestPainSuggestsEcgAndTroponin() {
        assertThat(items(AiTask.EXAM_SUGGESTIONS, ctx("Current visit: complaint: chest pain since morning.", "en")))
                .contains("12-lead ECG", "High-sensitivity troponin");
    }

    @Test
    void feverAndSoreThroatInArabicSuggestParacetamolAndAmoxicillin() {
        assertThat(items(AiTask.MEDICATION_SUGGESTIONS, ctx("الزيارة الحالية: حرارة والتهاب الحلق", "ar"))).containsExactly("paracetamol", "amoxicillin");
    }

    @Test
    void summaryCitesRecordedAllergies() {
        var c = ctx("Current visit", "en", new Source("S1", SourceType.ALLERGY, "h", "Allergy: Penicillin", "Allergy: Penicillin"));
        var out = demo.complete(PromptLibrary.build(AiTask.HISTORY_SUMMARY, c), AiTask.HISTORY_SUMMARY, c);
        var parsed = OutputParser.parse(AiTask.HISTORY_SUMMARY, out.text(), c, mapper);
        assertThat(parsed.summary()).contains("Penicillin").contains("[S1]");
    }

    @Test
    void followUpAnswersOnlyFromInstructions() {
        Source i1 = new Source("I1", SourceType.INSTRUCTION, "p", "Drink at least 2 litres of water a day.", "Drink at least 2 litres of water a day.");
        Source i2 = new Source("I2", SourceType.INSTRUCTION, "p", "You can shower normally from tomorrow.", "You can shower normally from tomorrow.");
        for (String[] qa : new String[][]{{"Can I shower today?", "I2"}, {"How much water should I drink?", "I1"}, {"Is it ok to drink coffee?", null}}) {
            var c = new PatientContext("", "", "en", false, null, List.of(i1, i2, new Source("Q", SourceType.QUESTION, null, "q", qa[0])));
            var out = demo.complete(null, AiTask.FOLLOWUP_ANSWER, c).text();
            if (qa[1] == null) assertThat(out).as(qa[0]).contains("\"covered\":false");
            else assertThat(out).as(qa[0]).contains("\"covered\":true").contains(qa[1]);
        }
    }
}
