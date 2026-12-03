package com.smartclinic.common.model;

/** Normalizes Arabic-Indic (٠-٩) and Eastern Arabic-Indic (۰-۹) digits to ASCII; common in MENA input. */
public final class Digits {
    private Digits() {}

    public static String toAscii(String s) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c >= '\u0660' && c <= '\u0669') b.append((char) ('0' + (c - '\u0660')));
            else if (c >= '\u06F0' && c <= '\u06F9') b.append((char) ('0' + (c - '\u06F0')));
            else b.append(c);
        }
        return b.toString();
    }
}
