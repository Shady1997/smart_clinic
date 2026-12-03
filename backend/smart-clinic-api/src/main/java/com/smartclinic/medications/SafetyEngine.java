package com.smartclinic.medications;

import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;

/**
 * Deterministic prescription safety checks (blueprint 6.5): allergies (ingredient + class cross-matching,
 * English and Arabic allergy names), pairwise interactions, duplicate therapy, and explicit alerts when
 * a check can't be performed. Pure logic with no I/O, so it is exhaustively unit-tested.
 *
 * Rule: a check that can't run is reported as an alert — never treated as passed.
 */
public final class SafetyEngine {
    public enum Type { ALLERGY, INTERACTION, DUPLICATE, UNVERIFIED_ITEM, UNMATCHED_ALLERGY, UNCHECKED_CURRENT_MEDICATION, DATA_UNAVAILABLE, DEMO_DATA }
    /** BLOCKING alerts must be acknowledged with a reason by the doctor before finalizing. */
    public enum Level { BLOCKING, WARNING, INFO }

    public record Ingredient(String name, List<String> classes) {}
    /** key: item id in the prescription, or "current:<n>" for existing medicines. */
    public record Item(String key, String displayName, List<Ingredient> ingredients, boolean verified) {}
    public record Allergy(String id, String text) {}
    public record CurrentText(String displayName) {}
    public record Alert(Type type, Level level, String code, List<String> itemKeys, Map<String, String> params) {}

    public record Input(List<Item> prescription, List<Item> current, List<CurrentText> uncheckedCurrent, List<Allergy> allergies,
                        Set<String> knownDrugTerms, boolean catalogAvailable, boolean interactionsAvailable, boolean demoData) {}

    /** Allergy words → normalised drug terms (ingredient names or class names). Extend from the licensed source. */
    static final Map<String, List<String>> ALIASES = new HashMap<>();
    /** Allergies that are not to medicines: recognised, so they don't produce "couldn't match" warnings. */
    static final Set<String> NON_DRUG = Set.of("latex", "peanut", "peanuts", "nuts", "egg", "eggs", "milk", "shellfish", "seafood", "fish",
            "pollen", "dust", "bee", "wasp", "cat", "dog", "mould", "mold", "gluten",
            "لاتكس", "فول سوداني", "مكسرات", "بيض", "لبن", "حليب", "مأكولات بحرية", "سمك", "غبار", "حبوب اللقاح", "نحل", "قطط", "جلوتين");

    static {
        alias("penicillins", "penicillin", "penicillins", "بنسلين", "البنسلين");
        alias("cephalosporins", "cephalosporin", "cephalosporins", "سيفالوسبورين");
        alias("sulfonamides", "sulfa", "sulpha", "sulfonamide", "sulfonamides", "سلفا", "السلفا");
        alias("nsaids", "nsaid", "nsaids", "anti-inflammatory", "مضادات الالتهاب غير الستيرويدية");
        alias("aspirin", "aspirin", "اسبرين", "الاسبرين", "أسبرين", "الأسبرين");
        alias("ibuprofen", "ibuprofen", "brufen", "بروفين", "البروفين", "ايبوبروفين", "إيبوبروفين");
        alias("macrolides", "macrolide", "macrolides");
        alias("fluoroquinolones", "quinolone", "quinolones", "fluoroquinolone", "fluoroquinolones");
        alias("opioids", "opioid", "opioids", "codeine", "morphine", "مورفين", "كودايين");
        alias("statins", "statin", "statins");
        alias("ace inhibitors", "ace inhibitor", "ace inhibitors");
        alias("metronidazole", "metronidazole", "flagyl", "فلاجيل", "ميترونيدازول");
        alias("paracetamol", "paracetamol", "acetaminophen", "panadol", "باراسيتامول", "بنادول");
    }

    private static void alias(String term, String... words) {
        for (String w : words) ALIASES.computeIfAbsent(norm(w), k -> new ArrayList<>()).add(term);
    }

    private SafetyEngine() {}

    public static List<Alert> check(Input in, Function<Set<String>, List<DrugInteraction>> interactionLookup) {
        List<Alert> alerts = new ArrayList<>();
        if (in.demoData()) alerts.add(new Alert(Type.DEMO_DATA, Level.INFO, "DEMO_DATA", List.of(), Map.of()));
        if (!in.catalogAvailable() || !in.interactionsAvailable()) {
            alerts.add(new Alert(Type.DATA_UNAVAILABLE, Level.BLOCKING, "DATA_UNAVAILABLE", List.of(),
                    Map.of("missing", !in.catalogAvailable() ? "catalog" : "interactions")));
        }

        for (Item it : in.prescription()) {
            if (!it.verified()) {
                alerts.add(new Alert(Type.UNVERIFIED_ITEM, Level.WARNING, "UNVERIFIED:" + it.key(), List.of(it.key()),
                        Map.of("drug", it.displayName())));
            }
        }
        for (CurrentText c : in.uncheckedCurrent()) {
            alerts.add(new Alert(Type.UNCHECKED_CURRENT_MEDICATION, Level.INFO, "UNCHECKED_CURRENT:" + norm(c.displayName()), List.of(),
                    Map.of("drug", c.displayName())));
        }

        allergies(in, alerts);
        duplicates(in, alerts);
        if (in.interactionsAvailable()) interactions(in, interactionLookup, alerts);

        alerts.sort(Comparator.comparing(Alert::level).thenComparing(Alert::type));
        return alerts;
    }

    private static void allergies(Input in, List<Alert> alerts) {
        for (Allergy a : in.allergies()) {
            String text = norm(a.text());
            Set<String> terms = new HashSet<>();
            ALIASES.forEach((word, mapped) -> { if (containsWord(text, word)) terms.addAll(mapped); });
            for (String known : in.knownDrugTerms()) if (containsWord(text, known)) terms.add(known);

            boolean recognised = !terms.isEmpty();
            if (!recognised && NON_DRUG.stream().anyMatch(w -> containsWord(text, norm(w)))) continue;
            if (!recognised) {
                alerts.add(new Alert(Type.UNMATCHED_ALLERGY, Level.WARNING, "UNMATCHED_ALLERGY:" + a.id(), List.of(),
                        Map.of("allergy", a.text())));
                continue;
            }
            for (Item it : in.prescription()) {
                for (Ingredient ing : it.ingredients()) {
                    String matchedBy = terms.contains(ing.name()) ? ing.name()
                            : ing.classes().stream().filter(terms::contains).findFirst().orElse(null);
                    if (matchedBy != null) {
                        alerts.add(new Alert(Type.ALLERGY, Level.BLOCKING, "ALLERGY:" + a.id() + ":" + ing.name(), List.of(it.key()),
                                Map.of("allergy", a.text(), "drug", it.displayName(), "ingredient", ing.name(), "matchedBy", matchedBy)));
                    }
                }
            }
        }
    }

    private static void duplicates(Input in, List<Alert> alerts) {
        List<Item> all = new ArrayList<>(in.prescription());
        all.addAll(in.current());
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < in.prescription().size(); i++) {
            Item x = in.prescription().get(i);
            for (int j = 0; j < all.size(); j++) {
                if (j <= i && j < in.prescription().size()) continue;
                Item y = all.get(j);
                for (Ingredient ix : x.ingredients()) {
                    for (Ingredient iy : y.ingredients()) {
                        if (ix.name().equals(iy.name()) && seen.add(x.key() + "|" + y.key() + "|" + ix.name())) {
                            alerts.add(new Alert(Type.DUPLICATE, Level.WARNING, "DUPLICATE:" + ix.name() + ":" + x.key() + ":" + y.key(),
                                    List.of(x.key(), y.key()), Map.of("ingredient", ix.name(), "drug", x.displayName(), "other", y.displayName())));
                        }
                    }
                }
            }
        }
    }

    private static void interactions(Input in, Function<Set<String>, List<DrugInteraction>> lookup, List<Alert> alerts) {
        List<Item> all = new ArrayList<>(in.prescription());
        all.addAll(in.current());
        Set<String> terms = new HashSet<>();
        all.forEach(it -> terms.addAll(terms(it)));
        if (terms.size() < 2) return;
        Map<String, DrugInteraction> rules = new HashMap<>();
        for (DrugInteraction r : lookup.apply(terms)) rules.put(r.getA() + "|" + r.getB(), r);

        Set<String> reported = new HashSet<>();
        for (int i = 0; i < in.prescription().size(); i++) {
            Item x = in.prescription().get(i);
            for (int j = i + 1; j < all.size(); j++) {
                Item y = all.get(j);
                for (String tx : terms(x)) {
                    for (String ty : terms(y)) {
                        if (tx.equals(ty)) continue;
                        String a = tx.compareTo(ty) < 0 ? tx : ty, b = tx.compareTo(ty) < 0 ? ty : tx;
                        DrugInteraction r = rules.get(a + "|" + b);
                        if (r == null) continue;
                        String code = "INTERACTION:" + a + "|" + b + ":" + x.key() + ":" + y.key();
                        if (!reported.add(code)) continue;
                        Level level = r.getSeverity() == DrugInteraction.Severity.CONTRAINDICATED || r.getSeverity() == DrugInteraction.Severity.MAJOR
                                ? Level.BLOCKING : r.getSeverity() == DrugInteraction.Severity.MODERATE ? Level.WARNING : Level.INFO;
                        Map<String, String> p = new HashMap<>();
                        p.put("drug", x.displayName());
                        p.put("other", y.displayName());
                        p.put("severity", r.getSeverity().name());
                        p.put("effect", Objects.toString(r.getEffect(), ""));
                        p.put("recommendation", Objects.toString(r.getRecommendation(), ""));
                        p.put("source", Objects.toString(r.getSource(), ""));
                        p.put("otherIsCurrent", String.valueOf(j >= in.prescription().size()));
                        alerts.add(new Alert(Type.INTERACTION, level, code, List.of(x.key(), y.key()), p));
                    }
                }
            }
        }
    }

    static Set<String> terms(Item it) {
        Set<String> t = new LinkedHashSet<>();
        for (Ingredient ing : it.ingredients()) {
            t.add(ing.name());
            for (String c : ing.classes()) t.add("class:" + c);
        }
        return t;
    }

    /** Lower case, no diacritics/tashkeel, unified alef/ya/ta marbuta, single spaces. */
    public static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFKD).replaceAll("\\p{M}", "")
                .replace("\u0640", "").replaceAll("[\u0622\u0623\u0625]", "\u0627").replace('\u0649', '\u064A').replace('\u0629', '\u0647')
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}+\\- ]", " ").replaceAll("\\s+", " ").trim();
        return n;
    }

    private static boolean containsWord(String text, String word) {
        if (word.isBlank()) return false;
        int idx = text.indexOf(word);
        while (idx >= 0) {
            boolean startOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int end = idx + word.length();
            boolean endOk = end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (startOk && endOk) return true;
            // Arabic: allow the definite article "ال" directly before the word.
            if (endOk && idx >= 2 && text.startsWith("ال", idx - 2) && (idx == 2 || !Character.isLetterOrDigit(text.charAt(idx - 3)))) return true;
            idx = text.indexOf(word, idx + 1);
        }
        return false;
    }
}
