package com.smartclinic.patients.service;

import java.text.Normalizer;
import java.util.Locale;

/** Folds names for search: Arabic letter variants, diacritics, tatweel, case and spacing. Pure; unit-tested. */
public final class SearchKeys {
    private SearchKeys() {}

    public static String of(String name) {
        if (name == null) return null;
        String n = Normalizer.normalize(name.trim(), Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")            // combining marks incl. Arabic harakat
                .replace("\u0640", "")               // tatweel
                .replaceAll("[\u0622\u0623\u0625]", "\u0627") // alef variants → bare alef
                .replace('\u0649', '\u064A')         // alef maqsura → ya
                .replace('\u0629', '\u0647')         // ta marbuta → ha
                .replaceAll("\\s+", " ");
        return n.toLowerCase(Locale.ROOT);
    }
}
