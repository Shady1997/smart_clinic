package com.smartclinic.specialty;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateValidatorTest {
    static SpecialtyTemplate.Field field(String key, SpecialtyTemplate.Field.Type type, boolean required, Double min, Double max, String... options) {
        var f = new SpecialtyTemplate.Field();
        f.setKey(key);
        f.setType(type);
        f.getLabel().setEn(key);
        f.setRequired(required);
        f.setMin(min);
        f.setMax(max);
        for (String o : options) {
            var op = new SpecialtyTemplate.Option();
            op.setValue(o);
            op.getLabel().setEn(o);
            f.getOptions().add(op);
        }
        return f;
    }

    static SpecialtyTemplate template() {
        var t = new SpecialtyTemplate();
        t.setCode("CARDIO_TEST");
        t.getName().setEn("Cardio");
        var s = new SpecialtyTemplate.Section();
        s.setKey("main");
        s.getTitle().setEn("Main");
        s.getFields().add(field("nyha", SpecialtyTemplate.Field.Type.SELECT, true, null, null, "I", "II", "III", "IV"));
        s.getFields().add(field("lvef", SpecialtyTemplate.Field.Type.NUMBER, false, 5.0, 85.0));
        s.getFields().add(field("pain", SpecialtyTemplate.Field.Type.SCALE, false, 0.0, 10.0));
        s.getFields().add(field("history", SpecialtyTemplate.Field.Type.MULTISELECT, false, null, null, "htn", "dm"));
        s.getFields().add(field("syncope", SpecialtyTemplate.Field.Type.BOOLEAN, false, null, null));
        s.getFields().add(field("echoDate", SpecialtyTemplate.Field.Type.DATE, false, null, null));
        t.getSections().add(s);
        return t;
    }

    @Test
    void validValuesAreNormalised() {
        List<String> errors = new ArrayList<>();
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("nyha", "II");
        in.put("lvef", "45");
        in.put("pain", 7);
        in.put("history", List.of("htn", "htn", "dm"));
        in.put("syncope", false);
        in.put("echoDate", "2026-11-01");
        in.put("ignoredBlank", null);
        var out = TemplateValidator.clean(template(), withoutUnknown(in), true, errors);
        assertThat(errors).isEmpty();
        assertThat(out).containsEntry("lvef", 45L).containsEntry("pain", 7L).containsEntry("history", List.of("htn", "dm"));
    }

    @Test
    void invalidValuesAndMissingRequiredAreReported() {
        List<String> errors = new ArrayList<>();
        TemplateValidator.clean(template(), Map.of("nyha", "V", "lvef", 95, "pain", 3.5, "history", List.of("cancer"),
                "syncope", "yes", "echoDate", "01/11/2026", "unknownField", "x"), false, errors);
        assertThat(errors).hasSize(7);

        List<String> required = new ArrayList<>();
        TemplateValidator.clean(template(), Map.of("lvef", 50), true, required);
        assertThat(required).containsExactly("nyha: required");
    }

    @Test
    void brokenDefinitionsAreRejected() {
        var t = template();
        t.setCode("bad code");
        t.getSections().get(0).getFields().add(field("nyha", SpecialtyTemplate.Field.Type.TEXT, false, null, null));
        t.getSections().get(0).getFields().add(field("choice", SpecialtyTemplate.Field.Type.SELECT, false, null, null));
        t.getSections().get(0).getFields().add(field("range", SpecialtyTemplate.Field.Type.NUMBER, false, 10.0, 1.0));
        var problems = TemplateValidator.definitionProblems(t);
        assertThat(problems).anyMatch(p -> p.startsWith("Code"))
                .anyMatch(p -> p.contains("unique"))
                .anyMatch(p -> p.contains("needs options"))
                .anyMatch(p -> p.contains("min is greater"));
        assertThat(TemplateValidator.definitionProblems(template())).isEmpty();
    }

    private static Map<String, Object> withoutUnknown(Map<String, Object> in) {
        in.remove("ignoredBlank");
        return in;
    }
}
