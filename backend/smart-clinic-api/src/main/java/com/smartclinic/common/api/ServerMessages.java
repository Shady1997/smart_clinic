package com.smartclinic.common.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Error messages in the reader's language. The server writes them in English; when the request asks for Arabic
 * (Accept-Language: ar…), the Arabic text is taken from i18n/server-messages-ar.json, which is generated from the
 * web app's own translations (frontend/web: UPDATE_SERVER_MESSAGES=1 npx vitest run server-messages), so both
 * always say the same thing. Anything without a translation falls back to a general Arabic message, never English.
 */
public final class ServerMessages {
    private static final Logger log = LoggerFactory.getLogger(ServerMessages.class);
    private static final Pattern NAMED = Pattern.compile("\\{\\{\\s*(\\w+)\\s*}}");
    private static final Pattern INDEXED = Pattern.compile("\\{(\\d+)}");

    private record Texts(Map<String, String> codes, Map<String, String> texts, Map<String, String> values,
                         Set<String> worded, String unexpected, List<Map.Entry<Pattern, String>> patterns) {}

    private static volatile Texts ar;

    private ServerMessages() {}

    /** The message to send: unchanged unless the current request asks for Arabic. */
    public static String localize(String code, String english, Object details) {
        if (!wantsArabic()) return english;
        try {
            return arabic(code, english, details);
        } catch (RuntimeException e) {
            return english;
        }
    }

    static String arabic(String code, String english, Object details) {
        Texts t = texts();
        if (t == null) return english;
        if (english != null && t.worded().contains(code)) {
            String exact = t.texts().get(english);
            if (exact != null) return exact;
            for (var p : t.patterns()) {
                Matcher m = p.getKey().matcher(english);
                if (m.matches()) {
                    Matcher idx = INDEXED.matcher(p.getValue());
                    StringBuilder out = new StringBuilder();
                    while (idx.find()) {
                        int i = Integer.parseInt(idx.group(1)) + 1;
                        String v = i <= m.groupCount() ? m.group(i) : "";
                        idx.appendReplacement(out, Matcher.quoteReplacement(t.values().getOrDefault(v, v)));
                    }
                    idx.appendTail(out);
                    return out.toString();
                }
            }
        }
        String general = t.codes().get(code);
        if (general == null) return t.unexpected();
        Map<?, ?> values = details instanceof Map<?, ?> m ? m : Map.of();
        Matcher m = NAMED.matcher(general);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            Object v = values.get(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(v == null ? "" : String.valueOf(v)));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static boolean wantsArabic() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a)) return false;
        String h = a.getRequest().getHeader("Accept-Language");
        return h != null && h.trim().toLowerCase().startsWith("ar");
    }

    @SuppressWarnings("unchecked")
    private static Texts texts() {
        Texts t = ar;
        if (t != null) return t;
        synchronized (ServerMessages.class) {
            if (ar != null) return ar;
            try (InputStream in = ServerMessages.class.getResourceAsStream("/i18n/server-messages-ar.json")) {
                if (in == null) return null;
                Map<String, Object> root = JsonMapper.builder().build().readValue(in, Map.class);
                Map<String, String> texts = (Map<String, String>) root.get("texts");
                List<Map.Entry<Pattern, String>> patterns = new ArrayList<>();
                texts.forEach((en, arText) -> {
                    if (!INDEXED.matcher(en).find()) return;
                    StringBuilder re = new StringBuilder("^");
                    Matcher m = INDEXED.matcher(en);
                    int last = 0;
                    while (m.find()) {
                        re.append(Pattern.quote(en.substring(last, m.start()))).append("(.+?)");
                        last = m.end();
                    }
                    re.append(Pattern.quote(en.substring(last))).append('$');
                    patterns.add(Map.entry(Pattern.compile(re.toString()), arText));
                });
                ar = new Texts((Map<String, String>) root.get("codes"), texts, (Map<String, String>) root.get("values"),
                        Set.copyOf((List<String>) root.get("worded")), (String) root.get("unexpected"), List.copyOf(patterns));
            } catch (Exception e) {
                log.warn("Arabic server messages not loaded: {}", e.getClass().getSimpleName());
                return null;
            }
            return ar;
        }
    }
}
