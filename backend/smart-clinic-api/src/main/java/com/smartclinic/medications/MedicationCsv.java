package com.smartclinic.medications;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.*;

/** CSV parsing (RFC 4180) and normalisation helpers for drug-data imports. Pure; unit-tested. */
public final class MedicationCsv {
    private MedicationCsv() {}

    public static List<Medication.Ingredient> ingredients(String spec) {
        List<Medication.Ingredient> out = new ArrayList<>();
        for (String part : spec.split(";")) {
            if (part.isBlank()) continue;
            String[] f = part.split(":", -1);
            var ing = new Medication.Ingredient();
            ing.setName(SafetyEngine.norm(f[0]));
            ing.setStrength(f.length > 1 ? blank(f[1]) : null);
            if (f.length > 2 && !f[2].isBlank()) {
                for (String c : f[2].split("\\|")) if (!c.isBlank()) ing.getClasses().add(SafetyEngine.norm(c));
            }
            out.add(ing);
        }
        return out;
    }

    public static String term(String raw) {
        String t = raw.trim();
        return t.toLowerCase(Locale.ROOT).startsWith("class:") ? "class:" + SafetyEngine.norm(t.substring(6)) : SafetyEngine.norm(t);
    }

    public static List<String> searchKeys(Medication m) {
        Set<String> keys = new LinkedHashSet<>();
        addPrefixes(keys, m.getBrandName());
        addPrefixes(keys, m.getBrandNameAr());
        m.getIngredients().forEach(i -> addPrefixes(keys, i.getName()));
        return new ArrayList<>(keys);
    }

    /** Word-start prefixes (2–20 chars) of every word, normalised, so "aug", "amox" and "أوج" all find Augmentin. */
    private static void addPrefixes(Set<String> keys, String text) {
        if (text == null) return;
        for (String word : SafetyEngine.norm(text).split(" ")) {
            for (int len = 2; len <= Math.min(20, word.length()); len++) keys.add(word.substring(0, len));
        }
    }

    static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    /** Minimal RFC 4180 CSV parser (quotes, escaped quotes, commas inside quotes). */
    public static List<String[]> parse(Reader reader) throws IOException {
        List<String[]> rows = new ArrayList<>();
        BufferedReader br = new BufferedReader(reader);
        StringBuilder field = new StringBuilder();
        List<String> row = new ArrayList<>();
        boolean quoted = false;
        int c;
        while ((c = br.read()) != -1) {
            char ch = (char) c;
            if (quoted) {
                if (ch == '"') {
                    br.mark(1);
                    int next = br.read();
                    if (next == '"') field.append('"');
                    else { quoted = false; if (next != -1) br.reset(); }
                } else field.append(ch);
            } else if (ch == '"') quoted = true;
            else if (ch == ',') { row.add(field.toString()); field.setLength(0); }
            else if (ch == '\n' || ch == '\r') {
                if (ch == '\r') { br.mark(1); if (br.read() != '\n') br.reset(); }
                row.add(field.toString()); field.setLength(0);
                if (!(row.size() == 1 && row.get(0).isBlank())) rows.add(row.toArray(String[]::new));
                row = new ArrayList<>();
            } else field.append(ch);
        }
        if (field.length() > 0 || !row.isEmpty()) { row.add(field.toString()); rows.add(row.toArray(String[]::new)); }
        return rows;
    }
}
