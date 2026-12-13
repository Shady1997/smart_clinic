package com.smartclinic.ai.scribe;

import com.smartclinic.ai.provider.OutputParser;
import com.smartclinic.common.Json;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Strict parsing of the scribe's JSON; invalid ICD-10 codes are dropped, lists are capped, text is length-limited. */
final class ScribeParser {
    static final Pattern ICD10 = Pattern.compile("^[A-Z][0-9][0-9A-Z](\\.[0-9A-Z]{1,4})?$");
    private static final Pattern BRACKETS = Pattern.compile("\\s*\\[(?:T|C|S\\d{1,3})]");

    private ScribeParser() {}

    static ScribeResult parse(String raw, ObjectMapper mapper, String id, String model, boolean demo) {
        JsonNode root = json(raw, mapper);
        List<ScribeResult.Dx> dx = new ArrayList<>();
        for (JsonNode d : root.path("diagnoses")) {
            if (dx.size() >= 5) break;
            String desc = clean(Json.text(d.path("description"), ""), 200);
            if (desc.isEmpty()) continue;
            String code = Json.text(d.path("icd10"), "").trim().toUpperCase(Locale.ROOT);
            if (!ICD10.matcher(code).matches()) code = null;
            String cert = "DIFFERENTIAL".equalsIgnoreCase(Json.text(d.path("certainty"), "")) ? "DIFFERENTIAL" : "PROVISIONAL";
            dx.add(new ScribeResult.Dx(desc, code, cert));
        }
        List<String> questions = texts(root.path("questions"), 5, 200);
        List<ScribeResult.Med> meds = new ArrayList<>();
        for (JsonNode m : root.path("medications")) {
            if (meds.size() >= 5) break;
            String name = clean(Json.text(m.path("genericName"), ""), 80).toLowerCase(Locale.ROOT);
            if (!name.isEmpty()) meds.add(new ScribeResult.Med(name, clean(Json.text(m.path("rationale"), ""), 300)));
        }
        String subjective = clean(Json.text(root.path("subjective"), ""), 4000);
        String cc = clean(Json.text(root.path("chiefComplaint"), ""), 200);
        if (subjective.isEmpty() && cc.isEmpty()) throw new OutputParser.InvalidOutputException("empty note");
        return new ScribeResult(id, cc, subjective, clean(Json.text(root.path("objective"), ""), 3000),
                clean(Json.text(root.path("assessment"), ""), 3000), clean(Json.text(root.path("plan"), ""), 3000),
                dx, questions, meds, texts(root.path("gaps"), 5, 300), model, demo);
    }

    private static List<String> texts(JsonNode arr, int max, int len) {
        List<String> out = new ArrayList<>();
        arr.forEach(x -> { String v = clean(Json.text(x, ""), len); if (!v.isEmpty() && out.size() < max) out.add(v); });
        return out;
    }

    private static String clean(String s, int max) {
        if (s == null) return "";
        s = BRACKETS.matcher(s).replaceAll("").trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static JsonNode json(String raw, ObjectMapper mapper) {
        if (raw == null) throw new OutputParser.InvalidOutputException("empty output");
        String t = raw.strip().replaceAll("(?s)^```(json)?\\s*", "").replaceAll("(?s)\\s*```$", "");
        int a = t.indexOf('{'), b = t.lastIndexOf('}');
        if (a < 0 || b <= a) throw new OutputParser.InvalidOutputException("no JSON object in output");
        try {
            JsonNode n = mapper.readTree(t.substring(a, b + 1));
            if (!n.isObject()) throw new OutputParser.InvalidOutputException("output is not an object");
            return n;
        } catch (OutputParser.InvalidOutputException e) {
            throw e;
        } catch (Exception e) {
            throw new OutputParser.InvalidOutputException("output is not valid JSON");
        }
    }
}
