package com.smartclinic.followup;

import com.smartclinic.medications.SafetyEngine;

import java.util.*;

/**
 * Deterministic emergency-sign detection in patient free text (English, Arabic and common Egyptian
 * phrasing). Always on, independent of AI and consent: a match shows emergency instructions to the
 * patient immediately and escalates to the doctor as URGENT. Over-triggering is preferred to missing.
 * The phrase list must be reviewed and extended by the clinical lead.
 */
public final class RedFlagDetector {
    /** phrase → sign (shown to the doctor). Phrases are matched after normalisation (no diacritics, unified alef/ya/ta marbuta). */
    private static final Map<String, String> PHRASES = new LinkedHashMap<>();

    static {
        sign("CHEST_PAIN", "chest pain", "chest tightness", "pain in my chest", "الم في الصدر", "ألم في الصدر", "وجع في الصدر", "ضيقه في الصدر", "صدري واجعني");
        sign("DIFFICULTY_BREATHING", "can't breathe", "cannot breathe", "cant breathe", "difficulty breathing", "short of breath", "shortness of breath",
                "struggling to breathe", "ضيق تنفس", "ضيق في التنفس", "صعوبه في التنفس", "مش قادر اتنفس", "مش عارف اتنفس", "نفسي مقطوع");
        sign("LOSS_OF_CONSCIOUSNESS", "fainted", "fainting", "passed out", "unconscious", "blacked out", "اغمي", "أغمي", "اغماء", "إغماء", "فقدان الوعي", "فقد الوعي");
        sign("SEIZURE", "seizure", "seizures", "convulsion", "convulsions", "having fits", "تشنج", "تشنجات", "نوبه صرع");
        sign("SEVERE_BLEEDING", "bleeding heavily", "heavy bleeding", "won't stop bleeding", "vomiting blood", "blood in vomit", "black stool",
                "نزيف", "نزف", "ترجيع دم", "قيء دم", "دم في القيء", "براز اسود");
        sign("STROKE_SIGNS", "face drooping", "slurred speech", "can't move my arm", "sudden weakness", "numb on one side",
                "وشي مايل", "كلامي تقيل", "ضعف مفاجئ", "تنميل في نص الجسم");
        sign("SELF_HARM", "suicide", "suicidal", "kill myself", "end my life", "hurt myself", "self harm",
                "انتحار", "انتحر", "اقتل نفسي", "انهي حياتي", "أنهي حياتي", "اذي نفسي", "أؤذي نفسي");
        sign("SEVERE_ALLERGIC_REACTION", "throat swelling", "swollen tongue", "lips swelling", "anaphylaxis", "تورم الحلق", "تورم اللسان", "تورم الشفايف", "تورم الشفاه");
    }

    private RedFlagDetector() {}

    private static void sign(String label, String... phrases) {
        for (String p : phrases) PHRASES.put(SafetyEngine.norm(p), label);
    }

    /** @return distinct signs found (empty if none). */
    public static List<String> detect(String text) {
        if (text == null || text.isBlank()) return List.of();
        String t = " " + SafetyEngine.norm(text) + " ";
        LinkedHashSet<String> found = new LinkedHashSet<>();
        PHRASES.forEach((phrase, label) -> {
            // Latin single words: whole word only ("seizure" but not inside other words).
            // Arabic and multi-word phrases: substring, so prefixes like the article "ال" or "و" still match.
            boolean latinWord = !phrase.contains(" ") && phrase.chars().allMatch(c -> c < 128);
            boolean hit = latinWord ? t.matches("(?s).*[^\\p{L}]" + java.util.regex.Pattern.quote(phrase) + "[^\\p{L}].*") : t.contains(phrase);
            if (hit) found.add(label);
        });
        return new ArrayList<>(found);
    }
}
