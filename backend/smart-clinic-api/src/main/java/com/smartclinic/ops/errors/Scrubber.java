package com.smartclinic.ops.errors;

import java.util.regex.Pattern;

/**
 * Removes anything that could be patient data from text sent to error tracking: quoted values, key/value blocks
 * (e.g. a duplicate-key message shows the key), emails, long numbers (IDs, phones) and Arabic text. Pure; tested.
 */
public final class Scrubber {
    private static final Pattern QUOTED = Pattern.compile("(\"[^\"]*\"|'[^']*')");
    private static final Pattern BRACES = Pattern.compile("\\{[^{}]*}");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
    private static final Pattern DIGITS = Pattern.compile("[0-9\\u0660-\\u0669]{6,}");
    private static final Pattern ARABIC = Pattern.compile("[\\u0600-\\u06FF]+([\\s\\u0600-\\u06FF]*)");

    private Scrubber() {}

    public static String clean(String text) {
        if (text == null) return null;
        String s = QUOTED.matcher(text).replaceAll("[value]");
        s = BRACES.matcher(s).replaceAll("{…}");
        s = EMAIL.matcher(s).replaceAll("[email]");
        s = DIGITS.matcher(s).replaceAll("[number]");
        s = ARABIC.matcher(s).replaceAll("[text]");
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
