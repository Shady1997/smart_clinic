package com.smartclinic.ai.provider;

import com.smartclinic.ai.context.PatientContext;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule-based stand-in for the visit scribe when no model is configured (development/demo only): it splits the
 * transcript into a note, picks out blood pressure, pulse and temperature said aloud, and recognises a few common
 * complaints. Real use needs the clinic's own model (Ollama).
 */
final class DemoScribe {
    private DemoScribe() {}

    private record Rule(Pattern words, String en, String ar, String icd) {}

    private static final List<Rule> RULES = List.of(
            new Rule(Pattern.compile("(?i)fever|temperature|حرار|سخون"), "Fever, unspecified", "حمى غير محددة", "R50.9"),
            new Rule(Pattern.compile("(?i)headache|صداع"), "Headache", "صداع", "R51"),
            new Rule(Pattern.compile("(?i)cough|كحة|سعال"), "Cough", "سعال", "R05"),
            new Rule(Pattern.compile("(?i)sore throat|throat|حلق|زور"), "Acute pharyngitis, unspecified", "التهاب البلعوم الحاد", "J02.9"),
            new Rule(Pattern.compile("(?i)tooth|teeth|ضرس|سنان|أسنان"), "Dental caries, unspecified", "تسوس الأسنان", "K02.9"),
            new Rule(Pattern.compile("(?i)stomach|abdominal|بطن|معدة"), "Abdominal pain, unspecified", "ألم بطني غير محدد", "R10.9"),
            new Rule(Pattern.compile("(?i)thirst|sugar|diabet|سكر|عطش"), "Type 2 diabetes mellitus without complications", "داء السكري من النوع 2", "E11.9"));

    static Map<String, Object> note(PatientContext ctx, boolean ar) {
        String t = ctx.find("T").map(PatientContext.Source::text).orElse("").trim();
        String first = t.split("[.!?؟\\n]")[0].trim();
        List<String> objective = new ArrayList<>();
        Matcher bp = Pattern.compile("(\\d{2,3})\\s*/\\s*(\\d{2,3})").matcher(t);
        if (bp.find()) objective.add((ar ? "الضغط " : "BP ") + bp.group(1) + "/" + bp.group(2) + " mmHg");
        Matcher pulse = Pattern.compile("(?i)(?:pulse|heart rate|نبض)\\D{0,12}(\\d{2,3})").matcher(t);
        if (pulse.find()) objective.add((ar ? "النبض " : "Pulse ") + pulse.group(1) + " bpm");
        Matcher temp = Pattern.compile("(3[5-9](?:[.,]\\d)?)\\s*(?:°|degrees|درجة)").matcher(t);
        if (temp.find()) objective.add((ar ? "الحرارة " : "Temperature ") + temp.group(1).replace(',', '.') + " °C");
        List<Map<String, Object>> dx = new ArrayList<>();
        for (Rule r : RULES) {
            if (dx.size() < 3 && r.words().matcher(t).find()) {
                dx.add(Map.of("description", ar ? r.ar() : r.en(), "icd10", r.icd(), "certainty", "PROVISIONAL", "sources", List.of("T")));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chiefComplaint", first.length() > 140 ? first.substring(0, 140) : first);
        out.put("subjective", t.length() > 1200 ? t.substring(0, 1200) : t);
        out.put("objective", String.join(ar ? "، " : ", ", objective));
        out.put("assessment", "");
        out.put("plan", "");
        out.put("diagnoses", dx);
        out.put("questions", ar
                ? List.of("منذ متى بدأت الأعراض؟", "هل تتناول أي أدوية حاليًا؟", "هل لديك حساسية من أي دواء؟")
                : List.of("When did the symptoms start?", "Are you taking any medicines now?", "Any allergy to medicines?"));
        out.put("medications", List.of());
        out.put("gaps", List.of(ar ? "نسخة تجريبية بقواعد ثابتة، وليست نموذج ذكاء اصطناعي." : "Demo rules, not an AI model."));
        return out;
    }
}
