package com.smartclinic.followup;

import com.smartclinic.specialty.SpecialtyTemplate;

import java.util.*;

/**
 * Check-in questions a doctor can include, each with a built-in red-flag rule. Questions reuse the
 * specialty-template field model, so the same validator and form renderer apply.
 * Thresholds are conservative defaults and must be reviewed by the clinical lead before use.
 */
public final class QuestionLibrary {
    public record Rule(Double above, Double below, Set<String> values, boolean worsening) {
        static Rule above(double v) { return new Rule(v, null, Set.of(), false); }
        static Rule outside(double low, double high) { return new Rule(high, low, Set.of(), false); }
        static Rule values(String... v) { return new Rule(null, null, Set.of(v), false); }
        static Rule worse() { return new Rule(null, null, Set.of("worse"), true); }
    }

    public record Question(SpecialtyTemplate.Field field, Rule rule, String redFlagText) {}

    public static final List<String> DEFAULT = List.of("overall", "temperature", "pain", "tookMedicines", "sideEffects");
    private static final Map<String, Question> ALL = new LinkedHashMap<>();

    static {
        add(select("overall", "Compared with your visit, how do you feel?", "مقارنة بزيارتك، كيف تشعر؟", true,
                o("better", "Better", "أفضل"), o("same", "The same", "كما هو"), o("worse", "Worse", "أسوأ")), Rule.worse(), null);
        add(number("temperature", "Temperature (if measured)", "درجة الحرارة (إن قستها)", 34, 43, "°C"), Rule.above(39.4), "TEMPERATURE_HIGH");
        add(scale("pain", "Pain now (0 = none, 10 = worst)", "الألم الآن (٠ = لا يوجد، ١٠ = أسوأ ألم)"), Rule.above(7.9), "PAIN_SEVERE");
        add(select("breathing", "Breathing", "التنفس", false, o("normal", "Normal", "طبيعي"), o("slightlyShort", "A little short of breath", "ضيق خفيف"),
                o("veryShort", "Very short of breath", "ضيق شديد")), Rule.values("veryShort"), "BREATHING_SEVERE");
        add(bool("tookMedicines", "Are you taking your medicines as prescribed?", "هل تتناول أدويتك كما وُصفت؟"), null, null);
        add(text("sideEffects", "Any side effects or new symptoms?", "هل لاحظت أي آثار جانبية أو أعراض جديدة؟"), null, null);
        add(number("bloodSugar", "Blood sugar reading", "قراءة السكر", 20, 600, "mg/dL"), Rule.outside(70, 300), "BLOOD_SUGAR_OUT_OF_RANGE");
        add(number("systolicBp", "Blood pressure — upper number", "ضغط الدم — الرقم الأعلى", 60, 260, "mmHg"), Rule.outside(90, 179), "BLOOD_PRESSURE_OUT_OF_RANGE");
        add(select("wound", "Wound or operation site", "الجرح أو مكان العملية", false, o("fine", "Looks fine", "سليم"),
                o("mildRedness", "Slight redness", "احمرار بسيط"), o("spreading", "Spreading redness, pus or opening", "احمرار ينتشر أو صديد أو انفتاح")),
                Rule.values("spreading"), "WOUND_WORSE");
        add(select("eatingDrinking", "Eating and drinking", "الأكل والشرب", false, o("normal", "Normal", "طبيعي"), o("less", "Less than usual", "أقل من المعتاد"),
                o("unable", "Unable to keep fluids down", "لا يستطيع الاحتفاظ بالسوائل")), Rule.values("unable"), "UNABLE_TO_DRINK");
    }

    private QuestionLibrary() {}

    public static Collection<Question> all() { return ALL.values(); }

    public static Optional<Question> get(String key) { return Optional.ofNullable(ALL.get(key)); }

    /** The check-in form for a plan: the "overall" question always comes first. */
    public static SpecialtyTemplate form(List<String> keys) {
        var t = new SpecialtyTemplate();
        t.setCode("FOLLOWUP_CHECKIN");
        t.getName().setEn("Check-in");
        t.getName().setAr("متابعة");
        var s = new SpecialtyTemplate.Section();
        s.setKey("checkIn");
        s.getTitle().setEn("How are you doing?");
        s.getTitle().setAr("كيف حالك؟");
        LinkedHashSet<String> ordered = new LinkedHashSet<>(List.of("overall"));
        ordered.addAll(keys);
        ordered.forEach(k -> get(k).ifPresent(q -> s.getFields().add(q.field())));
        t.getSections().add(s);
        return t;
    }

    /** Red flags triggered by structured answers (free text is checked separately by RedFlagDetector). */
    public static List<String> redFlags(Map<String, Object> answers) {
        List<String> flags = new ArrayList<>();
        answers.forEach((k, v) -> get(k).ifPresent(q -> {
            var r = q.rule();
            if (r == null || r.worsening()) return;
            if (v instanceof Number n) {
                double d = n.doubleValue();
                if (r.above() != null && d > r.above() || r.below() != null && d < r.below()) flags.add(q.redFlagText());
            } else if (v instanceof String s && r.values().contains(s)) {
                flags.add(q.redFlagText());
            }
        }));
        return flags;
    }

    public static boolean worsening(Map<String, Object> answers) {
        return "worse".equals(answers.get("overall"));
    }

    private static void add(SpecialtyTemplate.Field f, Rule r, String red) { ALL.put(f.getKey(), new Question(f, r, red)); }

    private static SpecialtyTemplate.Field base(String key, SpecialtyTemplate.Field.Type type, String en, String ar, boolean required) {
        var f = new SpecialtyTemplate.Field();
        f.setKey(key);
        f.setType(type);
        f.getLabel().setEn(en);
        f.getLabel().setAr(ar);
        f.setRequired(required);
        return f;
    }

    private static SpecialtyTemplate.Option o(String v, String en, String ar) {
        var o = new SpecialtyTemplate.Option();
        o.setValue(v);
        o.getLabel().setEn(en);
        o.getLabel().setAr(ar);
        return o;
    }

    private static SpecialtyTemplate.Field select(String k, String en, String ar, boolean required, SpecialtyTemplate.Option... opts) {
        var f = base(k, SpecialtyTemplate.Field.Type.SELECT, en, ar, required);
        f.getOptions().addAll(List.of(opts));
        return f;
    }

    private static SpecialtyTemplate.Field number(String k, String en, String ar, double min, double max, String unit) {
        var f = base(k, SpecialtyTemplate.Field.Type.NUMBER, en, ar, false);
        f.setMin(min);
        f.setMax(max);
        f.setStep(0.1);
        f.setUnit(unit);
        return f;
    }

    private static SpecialtyTemplate.Field scale(String k, String en, String ar) {
        var f = base(k, SpecialtyTemplate.Field.Type.SCALE, en, ar, false);
        f.setMin(0.0);
        f.setMax(10.0);
        f.setStep(1.0);
        return f;
    }

    private static SpecialtyTemplate.Field bool(String k, String en, String ar) { return base(k, SpecialtyTemplate.Field.Type.BOOLEAN, en, ar, false); }
    private static SpecialtyTemplate.Field text(String k, String en, String ar) { return base(k, SpecialtyTemplate.Field.Type.TEXT, en, ar, false); }
}
