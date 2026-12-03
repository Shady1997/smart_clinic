package com.smartclinic.followup;

import com.smartclinic.specialty.TemplateValidator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class QuestionLibraryTest {
    @Test
    void everyQuestionIsAValidFieldAndOverallComesFirst() {
        var form = QuestionLibrary.form(List.of("pain", "temperature", "breathing", "bloodSugar", "systolicBp", "wound", "eatingDrinking"));
        assertThat(TemplateValidator.definitionProblems(form)).isEmpty();
        assertThat(form.getSections().get(0).getFields().get(0).getKey()).isEqualTo("overall");
        assertThat(form.getSections().get(0).getFields().get(0).isRequired()).isTrue();
        assertThat(QuestionLibrary.all()).allMatch(q -> !q.field().getLabel().getEn().isBlank() && !q.field().getLabel().getAr().isBlank());
    }

    @Test
    void unknownKeysAreIgnoredAndDuplicatesCollapse() {
        var form = QuestionLibrary.form(List.of("pain", "pain", "nonsense"));
        assertThat(form.getSections().get(0).getFields()).extracting(f -> f.getKey()).containsExactly("overall", "pain");
    }

    @Test
    void thresholdsTriggerAtTheirBoundaries() {
        assertThat(QuestionLibrary.redFlags(Map.of("temperature", 39.5))).containsExactly("TEMPERATURE_HIGH");
        assertThat(QuestionLibrary.redFlags(Map.of("temperature", 39.4))).isEmpty();
        assertThat(QuestionLibrary.redFlags(Map.of("pain", 8L))).containsExactly("PAIN_SEVERE");
        assertThat(QuestionLibrary.redFlags(Map.of("pain", 7L))).isEmpty();
        assertThat(QuestionLibrary.redFlags(Map.of("bloodSugar", 69L))).containsExactly("BLOOD_SUGAR_OUT_OF_RANGE");
        assertThat(QuestionLibrary.redFlags(Map.of("bloodSugar", 70L))).isEmpty();
        assertThat(QuestionLibrary.redFlags(Map.of("bloodSugar", 301L))).containsExactly("BLOOD_SUGAR_OUT_OF_RANGE");
        assertThat(QuestionLibrary.redFlags(Map.of("systolicBp", 180L))).containsExactly("BLOOD_PRESSURE_OUT_OF_RANGE");
        assertThat(QuestionLibrary.redFlags(Map.of("systolicBp", 89L))).containsExactly("BLOOD_PRESSURE_OUT_OF_RANGE");
        assertThat(QuestionLibrary.redFlags(Map.of("systolicBp", 120L))).isEmpty();
        assertThat(QuestionLibrary.redFlags(Map.of("breathing", "veryShort"))).containsExactly("BREATHING_SEVERE");
        assertThat(QuestionLibrary.redFlags(Map.of("wound", "spreading"))).containsExactly("WOUND_WORSE");
        assertThat(QuestionLibrary.redFlags(Map.of("eatingDrinking", "unable"))).containsExactly("UNABLE_TO_DRINK");
        assertThat(QuestionLibrary.redFlags(Map.of("overall", "worse"))).isEmpty();   // worsening is routine, not a red flag
        assertThat(QuestionLibrary.worsening(Map.of("overall", "worse"))).isTrue();
        assertThat(QuestionLibrary.worsening(Map.of("overall", "same"))).isFalse();
    }

    @Test
    void answersAreValidatedLikeTemplateFields() {
        var form = QuestionLibrary.form(List.of("temperature", "pain"));
        List<String> errors = new ArrayList<>();
        TemplateValidator.clean(form, Map.of("temperature", 50, "pain", 3), true, errors);
        assertThat(errors).anyMatch(e -> e.startsWith("temperature"));   // out of range 34–43
        assertThat(errors).anyMatch(e -> e.startsWith("overall"));       // required
    }
}
