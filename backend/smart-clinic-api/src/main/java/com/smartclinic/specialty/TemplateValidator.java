package com.smartclinic.specialty;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Validates template definitions and the values recorded against them. Pure logic, unit-tested.
 * Values are checked on every save; required fields only when the visit is finalized.
 */
public final class TemplateValidator {
    private static final Pattern KEY = Pattern.compile("^[a-z][a-zA-Z0-9_]{0,39}$");
    private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,39}$");
    static final int MAX_SECTIONS = 20, MAX_FIELDS = 80, MAX_OPTIONS = 40, MAX_TEXT = 4000;

    private TemplateValidator() {}

    /** @return problems in the template definition (empty when valid). */
    public static List<String> definitionProblems(SpecialtyTemplate t) {
        List<String> p = new ArrayList<>();
        if (t.getCode() == null || !CODE.matcher(t.getCode()).matches()) p.add("Code must be UPPER_CASE letters, digits and _.");
        if (blank(t.getName().getEn()) && blank(t.getName().getAr())) p.add("Give the template a name.");
        if (t.getSections().isEmpty()) p.add("Add at least one section.");
        if (t.getSections().size() > MAX_SECTIONS) p.add("Too many sections.");
        Set<String> sectionKeys = new HashSet<>(), fieldKeys = new HashSet<>();
        int fields = 0;
        for (var s : t.getSections()) {
            if (s.getKey() == null || !KEY.matcher(s.getKey()).matches()) p.add("Invalid section key: " + s.getKey());
            else if (!sectionKeys.add(s.getKey())) p.add("Duplicate section key: " + s.getKey());
            if (blank(s.getTitle().getEn()) && blank(s.getTitle().getAr())) p.add("Section " + s.getKey() + " needs a title.");
            for (var f : s.getFields()) {
                fields++;
                if (f.getKey() == null || !KEY.matcher(f.getKey()).matches()) { p.add("Invalid field key: " + f.getKey()); continue; }
                if (!fieldKeys.add(f.getKey())) p.add("Field keys must be unique across the template: " + f.getKey());
                if (f.getType() == null) p.add("Field " + f.getKey() + " needs a type.");
                if (blank(f.getLabel().getEn()) && blank(f.getLabel().getAr())) p.add("Field " + f.getKey() + " needs a label.");
                if (f.getMin() != null && f.getMax() != null && f.getMin() > f.getMax()) p.add("Field " + f.getKey() + ": min is greater than max.");
                boolean choice = f.getType() == SpecialtyTemplate.Field.Type.SELECT || f.getType() == SpecialtyTemplate.Field.Type.MULTISELECT;
                if (choice) {
                    if (f.getOptions().isEmpty()) p.add("Field " + f.getKey() + " needs options.");
                    if (f.getOptions().size() > MAX_OPTIONS) p.add("Field " + f.getKey() + " has too many options.");
                    Set<String> values = new HashSet<>();
                    for (var o : f.getOptions()) {
                        if (blank(o.getValue()) || !values.add(o.getValue())) p.add("Field " + f.getKey() + " has empty or duplicate option values.");
                    }
                }
                if (f.getType() == SpecialtyTemplate.Field.Type.SCALE && (f.getMin() == null || f.getMax() == null)) {
                    p.add("Scale field " + f.getKey() + " needs min and max.");
                }
            }
        }
        if (fields == 0) p.add("Add at least one field.");
        if (fields > MAX_FIELDS) p.add("Too many fields (max " + MAX_FIELDS + ").");
        return p;
    }

    /**
     * Normalises and checks values. Unknown keys, wrong types, out-of-range numbers and invalid options
     * are errors; blank values are dropped. With finalizing=true, required fields must be present.
     */
    public static Map<String, Object> clean(SpecialtyTemplate t, Map<String, Object> values, boolean finalizing, List<String> errors) {
        Map<String, SpecialtyTemplate.Field> byKey = new LinkedHashMap<>();
        t.getSections().forEach(s -> s.getFields().forEach(f -> byKey.put(f.getKey(), f)));
        Map<String, Object> out = new LinkedHashMap<>();
        if (values != null) {
            for (var e : values.entrySet()) {
                var f = byKey.get(e.getKey());
                if (f == null) { errors.add(e.getKey() + ": not part of this template"); continue; }
                Object v = e.getValue();
                if (v == null || v instanceof String str && str.isBlank() || v instanceof Collection<?> c && c.isEmpty()) continue;
                Object cleaned = cleanOne(f, v, errors);
                if (cleaned != null) out.put(f.getKey(), cleaned);
            }
        }
        if (finalizing) {
            byKey.values().stream().filter(SpecialtyTemplate.Field::isRequired).filter(f -> !out.containsKey(f.getKey()))
                    .forEach(f -> errors.add(f.getKey() + ": required"));
        }
        return out;
    }

    private static Object cleanOne(SpecialtyTemplate.Field f, Object v, List<String> errors) {
        String k = f.getKey();
        switch (f.getType()) {
            case TEXT, TEXTAREA -> {
                if (!(v instanceof String s)) { errors.add(k + ": must be text"); return null; }
                if (s.length() > (f.getType() == SpecialtyTemplate.Field.Type.TEXT ? 300 : MAX_TEXT)) { errors.add(k + ": too long"); return null; }
                return s.trim();
            }
            case NUMBER, SCALE -> {
                Double d = v instanceof Number n ? n.doubleValue() : parse(v);
                if (d == null || d.isNaN() || d.isInfinite()) { errors.add(k + ": must be a number"); return null; }
                if (f.getMin() != null && d < f.getMin() || f.getMax() != null && d > f.getMax()) {
                    errors.add(k + ": must be between " + fmt(f.getMin()) + " and " + fmt(f.getMax()));
                    return null;
                }
                if (f.getType() == SpecialtyTemplate.Field.Type.SCALE && d != Math.rint(d)) { errors.add(k + ": must be a whole number"); return null; }
                return d == Math.rint(d) && Math.abs(d) < 1e15 ? (Object) (long) (double) d : d;
            }
            case BOOLEAN -> {
                if (!(v instanceof Boolean)) { errors.add(k + ": must be yes or no"); return null; }
                return v;
            }
            case DATE -> {
                try {
                    return LocalDate.parse(String.valueOf(v)).toString();
                } catch (DateTimeParseException e) {
                    errors.add(k + ": must be a date (YYYY-MM-DD)");
                    return null;
                }
            }
            case SELECT -> {
                if (!(v instanceof String s) || f.getOptions().stream().noneMatch(o -> o.getValue().equals(s))) {
                    errors.add(k + ": not one of the allowed options");
                    return null;
                }
                return s;
            }
            case MULTISELECT -> {
                if (!(v instanceof Collection<?> c)) { errors.add(k + ": must be a list"); return null; }
                List<String> picked = new ArrayList<>();
                for (Object o : c) {
                    if (!(o instanceof String s) || f.getOptions().stream().noneMatch(x -> x.getValue().equals(s))) {
                        errors.add(k + ": contains a value that is not an allowed option");
                        return null;
                    }
                    if (!picked.contains(s)) picked.add(s);
                }
                return picked;
            }
            default -> { return null; }
        }
    }

    private static Double parse(Object v) {
        try { return Double.valueOf(String.valueOf(v).trim()); } catch (NumberFormatException e) { return null; }
    }

    private static String fmt(Double d) {
        if (d == null) return "…";
        return d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(d);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
