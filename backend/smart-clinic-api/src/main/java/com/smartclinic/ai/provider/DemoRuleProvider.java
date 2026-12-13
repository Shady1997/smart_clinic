package com.smartclinic.ai.provider;

import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.ai.context.PatientContext.Source;
import com.smartclinic.ai.context.PatientContext.SourceType;
import com.smartclinic.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * NOT an AI model. A small keyword/rule engine that returns output in the same JSON shape a model
 * would, so the whole feature (citations, review, accept/reject, safety checks) works in development
 * and tests without a model. The UI labels its output as "Demo assistant".
 */
@Component
@ConditionalOnProperty(name = "app.ai.demo-enabled", havingValue = "true")
public class DemoRuleProvider implements AiModelProvider {
    private final ObjectMapper mapper;

    public DemoRuleProvider(ObjectMapper mapper, AppProperties props) { this.mapper = mapper; }

    @Override public Location location() { return Location.DEMO; }
    @Override public String modelName() { return "demo-rules-1"; }

    @Override
    public Completion complete(PromptSpec prompt, AiTask task, PatientContext ctx) {
        boolean ar = "ar".equals(ctx.language());
        Map<String, Object> out = switch (task) {
            case HISTORY_SUMMARY -> summary(ctx, ar);
            case EXAM_SUGGESTIONS -> exams(ctx, ar);
            case MEDICATION_SUGGESTIONS -> meds(ctx, ar);
            case FOLLOWUP_ANSWER -> followUp(ctx, ar);
            case VISIT_SCRIBE -> DemoScribe.note(ctx, ar);
        };
        try {
            return new Completion(mapper.writeValueAsString(out), modelName(), 0, 0);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> summary(PatientContext ctx, boolean ar) {
        List<Map<String, Object>> points = new ArrayList<>();
        List<String> sentences = new ArrayList<>();
        for (SourceType t : List.of(SourceType.ALLERGY, SourceType.CONDITION, SourceType.MEDICATION, SourceType.PRESCRIPTION, SourceType.RESULT, SourceType.VISIT)) {
            for (Source s : ctx.ofType(t)) {
                if (points.size() >= 10) break;
                points.add(Map.of("text", s.label(), "sources", List.of(s.ref())));
            }
        }
        for (SourceType t : List.of(SourceType.ALLERGY, SourceType.CONDITION, SourceType.MEDICATION)) {
            var list = ctx.ofType(t);
            if (list.isEmpty()) continue;
            String refs = String.join("", list.stream().map(s -> "[" + s.ref() + "]").toList());
            String names = String.join(", ", list.stream().map(s -> s.label().replaceFirst("^[^:]+: ", "")).toList());
            sentences.add((ar ? switch (t) { case ALLERGY -> "حساسية مسجلة: "; case CONDITION -> "أمراض مزمنة: "; default -> "أدوية حالية: "; }
                    : switch (t) { case ALLERGY -> "Recorded allergies: "; case CONDITION -> "Chronic conditions: "; default -> "Current medicines: "; })
                    + names + " " + refs + ".");
        }
        var visits = ctx.ofType(SourceType.VISIT);
        if (!visits.isEmpty()) sentences.add((ar ? "آخر زيارة مسجلة: " : "Most recent recorded visit: ") + visits.get(0).label() + " [" + visits.get(0).ref() + "].");
        List<String> gaps = new ArrayList<>();
        if (ctx.ofType(SourceType.ALLERGY).isEmpty()) gaps.add(ar ? "لا توجد حساسية مسجلة — تأكد من سؤال المريض." : "No allergies recorded — confirm with the patient.");
        if (ctx.ofType(SourceType.RESULT).isEmpty()) gaps.add(ar ? "لا توجد نتائج فحوصات مسجلة." : "No investigation results recorded.");
        if (sentences.isEmpty()) sentences.add(ar ? "لا توجد بيانات تاريخ مرضي كافية في السجل." : "There is little recorded history for this patient.");
        return Map.of("summary", String.join(" ", sentences), "keyPoints", points, "gaps", gaps);
    }

    private Map<String, Object> exams(PatientContext ctx, boolean ar) {
        String current = ctx.find("C").map(Source::text).orElse("").toLowerCase(Locale.ROOT);
        String history = String.join(" ", ctx.sources().stream().filter(s -> !s.ref().equals("C")).map(Source::text).toList()).toLowerCase(Locale.ROOT);
        List<Map<String, Object>> out = new ArrayList<>();
        boolean chestPain = has(current, "chest pain", "ألم في الصدر", "الم في الصدر", "chestpaintype=typical", "chestpaintype=atypical");
        boolean fever = has(current, "fever", "حرارة", "حمى") || current.matches("(?s).*temp (3[89]|4[0-2])\\..*");
        if (chestPain) {
            out.add(s("CARDIOLOGY", "12-lead ECG", current.contains("typical") ? "URGENT" : "ROUTINE", ar ? "ألم في الصدر في الزيارة الحالية [C]." : "Chest pain in the current visit [C].", "C"));
            out.add(s("LABORATORY", "High-sensitivity troponin", "URGENT", ar ? "لاستبعاد متلازمة الشريان التاجي الحادة مع ألم الصدر [C]." : "To exclude acute coronary syndrome given chest pain [C].", "C"));
        }
        if (fever) {
            out.add(s("LABORATORY", "Complete blood count (CBC)", "ROUTINE", ar ? "حرارة في الزيارة الحالية [C]." : "Fever in the current visit [C].", "C"));
            out.add(s("LABORATORY", "C-reactive protein (CRP)", "ROUTINE", ar ? "تقييم الالتهاب مع الحرارة [C]." : "Inflammation marker with fever [C].", "C"));
        }
        if (has(current, "sore throat", "التهاب الحلق", "الحلق", "throat")) {
            out.add(s("LABORATORY", "Rapid streptococcal antigen test", "ROUTINE", ar ? "التهاب الحلق [C]." : "Sore throat [C].", "C"));
        }
        if (has(current, "cough", "كحة", "سعال") && fever) {
            out.add(s("IMAGING", "Chest X-ray", "ROUTINE", ar ? "كحة مع حرارة [C]." : "Cough with fever [C].", "C"));
        }
        if (has(current, "thunderclap", "headachepattern=thunderclap")) {
            out.add(s("IMAGING", "Non-contrast CT brain", "URGENT", ar ? "صداع مفاجئ شديد [C]." : "Thunderclap headache [C].", "C"));
        }
        for (Source c : ctx.ofType(SourceType.CONDITION)) {
            String t = c.text().toLowerCase(Locale.ROOT);
            if (has(t, "diabetes", "سكر", "سكري")) {
                out.add(s("LABORATORY", "HbA1c", "ROUTINE", ar ? "مريض سكري — متابعة التحكم [" + c.ref() + "]." : "Known diabetes — monitoring control [" + c.ref() + "].", c.ref()));
            }
            if (has(t, "hypertension", "ضغط")) {
                out.add(s("LABORATORY", "Serum creatinine and electrolytes", "ROUTINE", ar ? "ضغط مرتفع — متابعة وظائف الكلى [" + c.ref() + "]." : "Hypertension — kidney function monitoring [" + c.ref() + "].", c.ref()));
            }
        }
        List<String> gaps = new ArrayList<>();
        if (!history.contains("result of")) gaps.add(ar ? "لا توجد نتائج سابقة للمقارنة." : "No previous results for comparison.");
        var unique = dedupe(out, "testName");
        return Map.of("suggestions", unique.subList(0, Math.min(8, unique.size())), "gaps", gaps);
    }

    private Map<String, Object> meds(PatientContext ctx, boolean ar) {
        String current = ctx.find("C").map(Source::text).orElse("").toLowerCase(Locale.ROOT);
        List<Map<String, Object>> out = new ArrayList<>();
        boolean fever = has(current, "fever", "حرارة", "حمى") || current.matches("(?s).*temp (3[89]|4[0-2])\\..*");
        if (fever || has(current, "pain", "ألم", "الم", "headache", "صداع")) {
            out.add(m("paracetamol", ar ? "خافض للحرارة ومسكن [C]." : "Antipyretic and analgesic [C]."));
        }
        if (has(current, "sore throat", "التهاب الحلق", "الحلق", "tonsil", "اللوز") && fever) {
            out.add(m("amoxicillin", ar ? "إذا رجّح الطبيب التهابًا بكتيريًا في الحلق [C]." : "If the doctor suspects bacterial pharyngitis [C]."));
        }
        if (has(current, "itch", "حكة", "rash", "طفح", "sneez", "عطس", "allerg")) {
            out.add(m("cetirizine", ar ? "أعراض تحسسية [C]." : "Allergic symptoms [C]."));
        }
        if (has(current, "heartburn", "حموضة", "reflux", "ارتجاع")) {
            out.add(m("omeprazole", ar ? "أعراض حموضة [C]." : "Heartburn symptoms [C]."));
        }
        return Map.of("suggestions", out, "gaps", List.of());
    }

    /** Picks the instruction sharing the most meaningful words with the question; otherwise "not covered". */
    private Map<String, Object> followUp(PatientContext ctx, boolean ar) {
        String q = com.smartclinic.medications.SafetyEngine.norm(ctx.find("Q").map(Source::text).orElse(""));
        Set<String> words = new HashSet<>();
        for (String w : q.split(" ")) {
            boolean arabic = w.codePoints().anyMatch(c -> c >= 0x0600 && c <= 0x06FF);
            if (w.length() >= (arabic ? 3 : 4) && !STOP.contains(w)) words.add(stem(w));
        }
        Source best = null;
        int bestScore = 0;
        for (Source s : ctx.ofType(SourceType.INSTRUCTION)) {
            int score = 0;
            for (String w : com.smartclinic.medications.SafetyEngine.norm(s.text()).split(" ")) if (words.contains(stem(w))) score++;
            if (score > bestScore) { bestScore = score; best = s; }
        }
        if (best == null || bestScore < 1) return Map.of("covered", false, "answer", "", "citations", List.of());
        String prefix = ar ? "حسب تعليمات طبيبك: " : "Your doctor's instructions say: ";
        return Map.of("covered", true, "answer", prefix + best.text(), "citations", List.of(best.ref()));
    }

    private static final Set<String> STOP = Set.of("what", "when", "should", "could", "would", "with", "this", "that", "have", "about", "after",
            "can't", "cant", "does", "will", "your", "from", "much", "many", "take", "need", "drink", "drinking", "okay", "still", "today",
            "tomorrow", "back", "allowed", "doctor", "هل", "ممكن", "اقدر", "امتي", "ازاي", "كده", "عشان", "بعد", "قبل", "ينفع", "اعمل", "لازم",
            "اشرب", "دكتور", "النهارده", "بكره");

    private static String stem(String w) {
        String x = w.replaceFirst("^(ال|وال|بال)", "");
        return x.length() > 5 && (x.endsWith("ing") || x.endsWith("ed")) ? x.replaceAll("(ing|ed)$", "") : x.replaceAll("s$", "");
    }

    private static Map<String, Object> s(String cat, String name, String priority, String why, String src) {
        return Map.of("category", cat, "testName", name, "priority", priority, "rationale", why, "sources", List.of(src));
    }

    private static Map<String, Object> m(String generic, String why) {
        return Map.of("genericName", generic, "rationale", why, "sources", List.of("C"));
    }

    private static boolean has(String text, String... words) {
        for (String w : words) if (text.contains(w)) return true;
        return false;
    }

    private static List<Map<String, Object>> dedupe(List<Map<String, Object>> list, String key) {
        Map<Object, Map<String, Object>> m = new LinkedHashMap<>();
        list.forEach(x -> m.putIfAbsent(x.get(key), x));
        return new ArrayList<>(m.values());
    }
}
