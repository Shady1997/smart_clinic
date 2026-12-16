package com.smartclinic.automation;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Keeps clinical content out of automatic messages (plan: "carries no diagnosis"). A simple word check in English
 * and Arabic for diagnosis, result and medicine words; clinics write reminders and invitations, not medical news.
 * Pure; unit-tested.
 */
public final class MessageRules {
    private static final List<String> WORDS = List.of(
            "diagnos", "result", "positive", "negative", "cancer", "tumor", "tumour", "hiv", "pregnan", "biopsy", "dose", "mg ", "tablet",
            "تشخيص", "نتيجة", "نتائج", "إيجابي", "ايجابي", "سلبي", "سرطان", "ورم", "حمل", "خزعة", "جرعة", "ملجم", "أقراص", "اقراص");

    private MessageRules() {}

    public static boolean clinical(String text) {
        if (text == null) return false;
        String t = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT) + " ";
        return WORDS.stream().anyMatch(t::contains);
    }
}
