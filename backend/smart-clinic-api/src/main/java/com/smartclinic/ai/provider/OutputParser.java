package com.smartclinic.ai.provider;

import com.smartclinic.common.Json;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strict parsing of model output. Malformed output is rejected as a whole (nothing partial is shown).
 * Citations are checked against the context: unknown refs are removed, and items left without any
 * valid source are kept but flagged "unsupported" so the doctor sees they aren't backed by the record.
 */
public final class OutputParser {
    public record Item(String kind, String text, String category, String priority, String rationale, List<String> sources, boolean unsupported) {}
    public record Parsed(String summary, List<Item> items, List<String> gaps, List<String> unknownRefs) {}

    public static class InvalidOutputException extends RuntimeException {
        public InvalidOutputException(String m) { super(m); }
    }

    private static final Pattern CITE = Pattern.compile("\\[(C|S\\d{1,3})]");
    private static final Set<String> CATEGORIES = Set.of("LABORATORY", "IMAGING", "CARDIOLOGY", "PATHOLOGY", "OTHER");

    private OutputParser() {}

    public static Parsed parse(AiTask task, String raw, PatientContext ctx, ObjectMapper mapper) {
        JsonNode root = json(raw, mapper);
        Set<String> valid = new HashSet<>();
        ctx.sources().forEach(s -> valid.add(s.ref()));
        Set<String> unknown = new TreeSet<>();
        List<Item> items = new ArrayList<>();
        List<String> gaps = new ArrayList<>();
        root.path("gaps").forEach(g -> { if (Json.isText(g) && !Json.text(g).isBlank() && gaps.size() < 5) gaps.add(limit(Json.text(g), 300)); });

        switch (task) {
            case HISTORY_SUMMARY -> {
                if (!Json.isText(root.path("summary"))) throw new InvalidOutputException("missing summary");
                String summary = limit(Json.text(root.path("summary")), 3000);
                collectCitations(summary, valid, unknown);
                for (JsonNode p : root.path("keyPoints")) {
                    if (items.size() >= 10 || !Json.isText(p.path("text"))) continue;
                    var src = sources(p.path("sources"), Json.text(p.path("text")), valid, unknown);
                    items.add(new Item("POINT", limit(Json.text(p.path("text")), 400), null, null, null, src, src.isEmpty()));
                }
                return new Parsed(summary, items, gaps, new ArrayList<>(unknown));
            }
            case EXAM_SUGGESTIONS -> {
                for (JsonNode s : root.path("suggestions")) {
                    if (items.size() >= 8) break;
                    String name = Json.text(s.path("testName"), "").trim();
                    if (name.isEmpty()) continue;
                    String cat = Json.text(s.path("category"), "OTHER").toUpperCase(Locale.ROOT);
                    if (!CATEGORIES.contains(cat)) cat = "OTHER";
                    String pr = "URGENT".equalsIgnoreCase(Json.text(s.path("priority"))) ? "URGENT" : "ROUTINE";
                    String why = limit(Json.text(s.path("rationale"), ""), 500);
                    var src = sources(s.path("sources"), why, valid, unknown);
                    items.add(new Item("EXAM", limit(name, 200), cat, pr, why, src, src.isEmpty()));
                }
            }
            case VISIT_SCRIBE, FOLLOWUP_ANSWER -> throw new InvalidOutputException("parsed elsewhere");
            case MEDICATION_SUGGESTIONS -> {
                for (JsonNode s : root.path("suggestions")) {
                    if (items.size() >= 5) break;
                    String name = Json.text(s.path("genericName"), "").trim().toLowerCase(Locale.ROOT);
                    if (name.isEmpty() || name.length() > 80) continue;
                    String why = limit(Json.text(s.path("rationale"), ""), 500);
                    var src = sources(s.path("sources"), why, valid, unknown);
                    items.add(new Item("MEDICATION", name, null, null, why, src, src.isEmpty()));
                }
            }
        }
        return new Parsed(null, items, gaps, new ArrayList<>(unknown));
    }

    private static JsonNode json(String raw, ObjectMapper mapper) {
        if (raw == null) throw new InvalidOutputException("empty output");
        String t = raw.strip().replaceAll("(?s)^```(json)?\\s*", "").replaceAll("(?s)\\s*```$", "");
        int a = t.indexOf('{'), b = t.lastIndexOf('}');
        if (a < 0 || b <= a) throw new InvalidOutputException("no JSON object in output");
        try {
            JsonNode n = mapper.readTree(t.substring(a, b + 1));
            if (!n.isObject()) throw new InvalidOutputException("output is not an object");
            return n;
        } catch (InvalidOutputException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidOutputException("output is not valid JSON");
        }
    }

    private static List<String> sources(JsonNode arr, String text, Set<String> valid, Set<String> unknown) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        arr.forEach(x -> { String r = Json.text(x, ""); if (valid.contains(r)) out.add(r); else if (!r.isBlank()) unknown.add(r); });
        collectCitations(text, valid, unknown).forEach(out::add);
        return new ArrayList<>(out);
    }

    private static List<String> collectCitations(String text, Set<String> valid, Set<String> unknown) {
        List<String> found = new ArrayList<>();
        if (text == null) return found;
        Matcher m = CITE.matcher(text);
        while (m.find()) {
            if (valid.contains(m.group(1))) found.add(m.group(1)); else unknown.add(m.group(1));
        }
        return found;
    }

    private static String limit(String s, int max) {
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }
}
