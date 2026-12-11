package com.smartclinic.voice;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Understands short spoken clinic-setup instructions in Arabic (Egyptian and standard) and English, e.g.
 * "من السبت للخميس من 5 لـ 10 بالليل والجمعة إجازة", "إجازة من 20 لحد 25 ديسمبر", "مدة الكشف 20 دقيقة",
 * "سعر الكشف 300 جنيه", "خصم الحجز أونلاين 10%", "ضيف سكرتيرة sara@gmail.com",
 * "Sunday to Thursday 9am to 5pm", "vacation from 20 to 25 December".
 * Rule-based and fully offline (no external service). Anything not understood is returned as such.
 */
public final class VoiceCommandParser {
    public record Result(List<VoiceCommand> commands, List<String> notUnderstood, String normalized) {}

    static final List<DayOfWeek> WEEK = List.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);

    private static final Map<String, DayOfWeek> DAYS = new LinkedHashMap<>();
    private static final Map<String, Integer> MONTHS = new LinkedHashMap<>();
    private static final Map<String, Integer> NUMBERS = new LinkedHashMap<>();
    static {
        put(DAYS, DayOfWeek.SATURDAY, "السبت", "saturday", "sat");
        put(DAYS, DayOfWeek.SUNDAY, "الاحد", "الحد", "sunday", "sun");
        put(DAYS, DayOfWeek.MONDAY, "الاثنين", "الاتنين", "الاثنين", "اتنين", "monday", "mon");
        put(DAYS, DayOfWeek.TUESDAY, "الثلاثاء", "الثلاثا", "التلات", "التلاتاء", "التلاتا", "الثلاث", "tuesday", "tues", "tue");
        put(DAYS, DayOfWeek.WEDNESDAY, "الاربعاء", "الاربعا", "الاربع", "wednesday", "wed");
        put(DAYS, DayOfWeek.THURSDAY, "الخميس", "خميس", "thursday", "thurs", "thu");
        put(DAYS, DayOfWeek.FRIDAY, "الجمعه", "جمعه", "friday", "fri");
        String[][] months = {{"يناير", "january", "jan"}, {"فبراير", "february", "feb"}, {"مارس", "march", "mar"},
                {"ابريل", "april", "apr"}, {"مايو", "may"}, {"يونيو", "يونيه", "june", "jun"}, {"يوليو", "يوليه", "july", "jul"},
                {"اغسطس", "august", "aug"}, {"سبتمبر", "september", "sep", "sept"}, {"اكتوبر", "october", "oct"},
                {"نوفمبر", "november", "nov"}, {"ديسمبر", "december", "dec"}};
        for (int i = 0; i < months.length; i++) for (String m : months[i]) MONTHS.put(m, i + 1);
        String[][] nums = {{"1", "واحد", "واحده", "one"}, {"2", "اتنين", "اثنين", "two"}, {"3", "تلاته", "ثلاثه", "three"},
                {"4", "اربعه", "four"}, {"5", "خمسه", "five"}, {"6", "سته", "six"}, {"7", "سبعه", "seven"},
                {"8", "تمانيه", "ثمانيه", "تمنيه", "eight"}, {"9", "تسعه", "nine"}, {"10", "عشره", "ten"},
                {"11", "حداشر", "احداشر", "eleven"}, {"12", "اتناشر", "اثناشر", "twelve"}, {"15", "ربعتاشر", "خمستاشر", "fifteen"},
                {"20", "عشرين", "twenty"}, {"30", "تلاتين", "ثلاثين", "thirty"}, {"40", "اربعين", "forty"},
                {"45", "خمسه واربعين", "forty five"}, {"50", "خمسين", "fifty"}, {"60", "ستين", "sixty"},
                {"100", "ميه", "مائه", "مية", "hundred"}, {"200", "ميتين", "مائتين"}, {"300", "تلتميه", "ثلاثمائه", "تلتمية"},
                {"400", "ربعميه", "اربعمائه"}, {"500", "خمسميه", "خمسمائه"}, {"1000", "الف", "thousand"}};
        // longest first so "خمسه واربعين" wins over "خمسه"
        List<String[]> all = new ArrayList<>(Arrays.asList(nums));
        List<Map.Entry<String, Integer>> words = new ArrayList<>();
        for (String[] n : all) for (int i = 1; i < n.length; i++) words.add(Map.entry(n[i], Integer.parseInt(n[0])));
        words.sort((a, b) -> b.getKey().length() - a.getKey().length());
        for (var e : words) NUMBERS.put(e.getKey(), e.getValue());
    }

    private static void put(Map<String, DayOfWeek> m, DayOfWeek d, String... names) { for (String n : names) m.put(n, d); }

    private static final String DAY_ALT;
    private static final String MONTH_ALT;
    static {
        List<String> d = new ArrayList<>(DAYS.keySet());
        d.sort((a, b) -> b.length() - a.length());
        DAY_ALT = String.join("|", d);
        List<String> m = new ArrayList<>(MONTHS.keySet());
        m.sort((a, b) -> b.length() - a.length());
        MONTH_ALT = String.join("|", m);
    }

    private static final String RANGE = "(?:الى|إلى|الي|لحد|حتى|حتي|لغايه|لغاية|للساعه|ل|لـ|to|till|until|through|thru|-|–)";
    private static final String MARK = "(?:am|pm|a\\.m\\.|p\\.m\\.|ص|م|صباحا|صباحاً|الصبح|صبح|الصباح|صباح|الضهر|الظهر|ظهرا|ضهرا|العصر|عصرا|المغرب|مغربا|مساء|مساءا|مساءً|المسا|بالليل|ليلا|بليل|الليل|in the morning|in the evening|at night|noon|midnight|منتصف الليل)";
    private static final String TIME = "(\\d{1,2})(?::(\\d{2}))?\\s*(ونص|ونصف|وربع|الا ربع|half|thirty)?\\s*(" + MARK + ")?";
    private static final Pattern TIME_RANGE = Pattern.compile(
            "(?:من|from)?\\s*(?:الساعه|الساعة)?\\s*" + TIME + "\\s*(?:و\\s*)?" + RANGE + "\\s*(?:الساعه|الساعة)?\\s*" + TIME,
            Pattern.UNICODE_CASE);
    private static final Pattern DAY_RANGE = Pattern.compile(
            "(?:من|from)?\\s*(?:يوم\\s*)?(" + DAY_ALT + ")\\s*" + RANGE + "\\s*(?:يوم\\s*)?(" + DAY_ALT + ")");
    private static final Pattern DAY_WORD = Pattern.compile("(?<![\\p{L}])(?:و)?(" + DAY_ALT + ")(?![\\p{L}])");
    private static final Pattern EXCEPT = Pattern.compile("(?:ما عدا|ماعدا|ماعد|الا|غير|except|but not|excluding)\\s+((?:(?:و|and|,|\\s)*(?:" + DAY_ALT + "))+)");
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final Pattern DATE_NUM = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*[/\\-.]\\s*(\\d{1,2})(?:\\s*[/\\-.]\\s*(\\d{2,4}))?(?!\\d)");
    private static final Pattern DATE_RANGE_SHARED_MONTH = Pattern.compile(
            "(?:من|from)?\\s*(?:يوم\\s*)?(\\d{1,2})\\s*" + RANGE + "\\s*(?:يوم\\s*)?(\\d{1,2})\\s*(?:من\\s*|of\\s*)?(?:شهر\\s*)?(" + MONTH_ALT + ")(?:\\s*(\\d{4}))?");
    private static final Pattern DATE_WORD = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*(?:من\\s*|of\\s*)?(?:شهر\\s*)?(" + MONTH_ALT + ")(?:\\s*(\\d{4}))?");
    private static final Pattern NUMBER = Pattern.compile("(\\d{1,6})");
    private static final Pattern OFF_TAIL = Pattern.compile("\\s(?:و|and\\s)(?:" + DAY_ALT + ")(?![\\p{L}]).*(?:اجازه|عطله|مقفول|قافل|off|closed)");

    private VoiceCommandParser() {}

    public static Result parse(String text, LocalDate today) {
        String norm = normalize(text);
        List<VoiceCommand> out = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (String clause : clauses(norm)) {
            if (clause.isBlank()) continue;
            int before = out.size();
            parseClause(clause, today, out);
            if (out.size() == before && clause.replaceAll("[^\\p{L}\\d]", "").length() > 2) unknown.add(clause.trim());
        }
        return new Result(merge(out), unknown, norm);
    }

    // ── Normalizing ──────────────────────────────────────────────────────────────────────────────

    static String normalize(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') b.append((char) ('0' + (c - '۰')));
            else if (c >= 'ً' && c <= 'ْ' || c == 'ـ') continue; // harakat, tatweel
            else if (c == 'أ' || c == 'إ' || c == 'آ') b.append('ا');
            else if (c == 'ى') b.append('ي');
            else if (c == 'ة') b.append('ه');
            else if (c == '٪') b.append('%');
            else if (c == '،' || c == '؛' || c == '؟') b.append(',');
            else b.append(Character.toLowerCase(c));
        }
        String t = " " + b.toString().replaceAll("\\s+", " ") + " ";
        // spoken email: "sara at gmail dot com", "سارة ات جيميل دوت كوم"
        t = t.replaceAll("\\s(?:at|ات|آت)\\s(?=[a-z0-9])", "@").replaceAll("(?<=[a-z0-9])\\s(?:dot|دوت|نقطه)\\s(?=[a-z])", ".");
        t = t.replaceAll("(?<=[a-z0-9])\\s*@\\s*(?=[a-z0-9])", "@").replaceAll("(?<=@[a-z0-9-]{1,40})\\s*\\.\\s*(?=[a-z])", ".");
        t = t.replace("جيميل", "gmail").replace("هوتميل", "hotmail").replace("ياهو", "yahoo").replace("كوم", "com");
        for (var e : NUMBERS.entrySet()) {
            t = t.replaceAll("(?<![\\p{L}])(?:و)?" + Pattern.quote(e.getKey()) + "(?![\\p{L}])", " " + e.getValue() + " ");
        }
        t = t.replaceAll("(?<=\\d)\\s*(?:في الميه|في المية|بالميه|بالمية|percent|per cent)", "%");
        t = t.replaceAll("\\bلـ\\s*", " ل ").replaceAll("(?<![\\p{L}])ل(?=\\d)", "ل ").replaceAll("(?<![\\p{L}])لل(?=" + DAY_ALT + "|ساعه)", "ل ال");
        return t.replaceAll("\\s+", " ").trim();
    }

    static List<String> clauses(String t) {
        String s = t.replaceAll("\\.(?=\\s|$)", ",").replaceAll("(?<!\\d)\\.(?!\\d|[a-z])", ",")
                .replaceAll("\\s(?:وكمان|كمان|وايضا|ايضا|وبعدين|ثم|also|then|and also)\\s", ",");
        List<String> out = new ArrayList<>();
        for (String part : s.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            // "من السبت للخميس من 5 ل 10 والجمعه اجازه": the days-off part after the hours is its own clause.
            int lastDigit = -1;
            for (int i = 0; i < p.length(); i++) if (Character.isDigit(p.charAt(i))) lastDigit = i;
            Matcher m = OFF_TAIL.matcher(p);
            if (lastDigit >= 0 && m.find(lastDigit + 1)) {
                out.add(p.substring(0, m.start()).trim());
                out.add(p.substring(m.start()).trim());
            } else {
                out.add(p);
            }
        }
        return out;
    }

    // ── One clause ───────────────────────────────────────────────────────────────────────────────

    static void parseClause(String c, LocalDate today, List<VoiceCommand> out) {
        Matcher em = EMAIL.matcher(c);
        if (em.find()) {
            out.add(VoiceCommand.invite(em.group(), role(c)));
            return;
        }
        boolean onlineWord = c.matches(".*(اونلاين|اون لاين|online|من النت|الانترنت).*");
        if (c.matches(".*(خصم|discount).*")) {
            Matcher m = Pattern.compile("(\\d{1,2})\\s*%|%\\s*(\\d{1,2})|(\\d{1,2})").matcher(c);
            if (m.find()) {
                int p = Integer.parseInt(Optional.ofNullable(m.group(1)).orElse(Optional.ofNullable(m.group(2)).orElse(m.group(3))));
                out.add(VoiceCommand.discount(Math.min(p, 50)));
                return;
            }
        }
        if (onlineWord && c.matches(".*(حجز|الحجز|booking|bookings|book).*")) {
            boolean off = c.matches(".*(وقف|اوقف|اقفل|قفل|الغي|امنع|stop|disable|turn off|close|no online).*");
            boolean on = c.matches(".*(شغل|افتح|فعل|اسمح|enable|turn on|open|allow|start).*");
            if (off || on) {
                out.add(VoiceCommand.onlineBooking(!off));
                return;
            }
        }
        if (c.matches(".*(مده|مدة|وقت|طول|length|slot|duration|each appointment|every appointment).*")
                && c.matches(".*(دقيقه|دقايق|دقائق|min|minute|minutes).*")) {
            Matcher m = NUMBER.matcher(c);
            if (m.find()) {
                int min = Integer.parseInt(m.group(1));
                if (min >= 5 && min <= 240) { out.add(VoiceCommand.slot(min)); return; }
            }
        }
        if (c.matches(".*(سعر|ثمن|تمن|رسوم|حق الكشف|fee|price|charge|cost).*") && !c.matches(".*(خصم|discount).*")) {
            Matcher m = NUMBER.matcher(c);
            if (m.find()) { out.add(VoiceCommand.fee(Long.parseLong(m.group(1)))); return; }
        }

        boolean offWord = c.matches(".*(اجازه|عطله|اجازات|مقفول|قافل|مش هشتغل|مبشتغلش|vacation|holiday|leave|off|closed|day off|no work).*");
        if (offWord) {
            var range = dates(c, today);
            if (range != null) { out.add(VoiceCommand.timeOff(range[0], range[1])); return; }
            var days = days(c);
            if (!days.isEmpty()) { out.add(VoiceCommand.daysOff(names(days))); return; }
        }

        Matcher tr = TIME_RANGE.matcher(c);
        while (tr.find()) {
            String[] hm = times(tr);
            if (hm == null) continue;
            var days = days(c);
            List<DayOfWeek> excluded = except(c);
            if (days.isEmpty() || c.matches(".*(كل يوم|كل الايام|طول الاسبوع|يوميا|every day|everyday|daily|all week|all days).*")) {
                days = new ArrayList<>(WEEK);
            }
            days.removeAll(excluded);
            if (days.isEmpty()) return;
            out.add(VoiceCommand.hours(names(days), hm[0], hm[1]));
            if (!excluded.isEmpty()) out.add(VoiceCommand.daysOff(names(excluded)));
            return;
        }
    }

    static String role(String c) {
        if (c.matches(".*(سكرتير|سكرتاري|استقبال|ريسبشن|receptionist|secretary|reception).*")) return "RECEPTIONIST";
        if (c.matches(".*(محاسب|accountant).*")) return "ACCOUNTANT";
        if (c.matches(".*(مدير|manager).*")) return "CLINIC_MANAGER";
        if (c.matches(".*(دكتور|طبيب|doctor|physician).*")) return "DOCTOR";
        return "MEDICAL_ASSISTANT";
    }

    // ── Days ─────────────────────────────────────────────────────────────────────────────────────

    static List<DayOfWeek> days(String c) {
        String withoutExcept = EXCEPT.matcher(c).replaceAll(" ");
        LinkedHashSet<DayOfWeek> out = new LinkedHashSet<>();
        Matcher r = DAY_RANGE.matcher(withoutExcept);
        String rest = withoutExcept;
        while (r.find()) {
            int a = WEEK.indexOf(DAYS.get(r.group(1))), b = WEEK.indexOf(DAYS.get(r.group(2)));
            for (int i = a; ; i = (i + 1) % 7) { out.add(WEEK.get(i)); if (i == b) break; }
            rest = rest.replace(r.group(), " ");
        }
        Matcher w = DAY_WORD.matcher(rest);
        while (w.find()) out.add(DAYS.get(w.group(1)));
        List<DayOfWeek> list = new ArrayList<>(out);
        list.sort(Comparator.comparingInt(WEEK::indexOf));
        return list;
    }

    static List<DayOfWeek> except(String c) {
        Matcher m = EXCEPT.matcher(c);
        List<DayOfWeek> out = new ArrayList<>();
        while (m.find()) {
            Matcher w = DAY_WORD.matcher(m.group(1));
            while (w.find()) out.add(DAYS.get(w.group(1)));
        }
        return out;
    }

    static List<String> names(Collection<DayOfWeek> days) { return days.stream().map(Enum::name).toList(); }

    // ── Times ────────────────────────────────────────────────────────────────────────────────────

    /** [start, end] as HH:mm (end "00:00" = midnight), or null when not a plausible range of hours. */
    static String[] times(Matcher m) {
        int h1 = Integer.parseInt(m.group(1)), h2 = Integer.parseInt(m.group(5));
        if (h1 > 24 || h2 > 24) return null;
        int m1 = minutes(m.group(2), m.group(3)), m2 = minutes(m.group(6), m.group(7));
        if (m1 < 0) { h1 -= 1; m1 = 45; }
        if (m2 < 0) { h2 -= 1; m2 = 45; }
        Boolean pm1 = pm(m.group(4), h1), pm2 = pm(m.group(8), h2);
        boolean midnight2 = m.group(8) != null && m.group(8).matches("midnight|منتصف الليل") || (h2 == 12 && m.group(8) != null && m.group(8).matches("بالليل|ليلا|بليل|الليل|at night"));
        if (h1 <= 12 && h2 <= 12) {
            if (pm2 == null && pm1 != null) pm2 = h2 <= h1 && !pm1 ? Boolean.TRUE : pm1;
            if (pm1 == null && pm2 != null) pm1 = pm2 && h1 < h2 ? Boolean.TRUE : (pm2 && h1 == 12 ? Boolean.TRUE : Boolean.FALSE);
            if (pm1 == null) pm1 = h1 >= 1 && h1 <= 7;          // "من 5 لـ 10" at a clinic = evening
            if (pm2 == null) pm2 = pm1 || h2 <= h1;
            h1 = to24(h1, pm1);
            h2 = to24(h2, pm2);
        }
        if (midnight2 || h2 == 24) { h2 = 24; m2 = 0; }
        int start = h1 * 60 + m1, end = h2 * 60 + m2;
        if (end <= start || start < 0 || end > 24 * 60) return null;
        return new String[]{hhmm(start), end == 24 * 60 ? "00:00" : hhmm(end)};
    }

    private static int minutes(String mm, String word) {
        if (mm != null) return Integer.parseInt(mm);
        if (word == null) return 0;
        return switch (word) {
            case "ونص", "ونصف", "half", "thirty" -> 30;
            case "وربع" -> 15;
            default -> -1; // "الا ربع": quarter to
        };
    }

    /** true = afternoon/evening, false = morning, null = not said. */
    private static Boolean pm(String mark, int h) {
        if (mark == null) return null;
        if (mark.matches("am|a\\.m\\.|ص|صباحا|صباحاً|الصبح|صبح|الصباح|صباح|in the morning")) return false;
        if (mark.matches("الضهر|الظهر|ظهرا|ضهرا|noon")) return h != 12 && h <= 6;
        return true;
    }

    private static int to24(int h, boolean pm) {
        if (pm && h < 12) return h + 12;
        if (!pm && h == 12) return 0;
        return h;
    }

    private static String hhmm(int minutes) { return String.format("%02d:%02d", minutes / 60, minutes % 60); }

    // ── Dates ────────────────────────────────────────────────────────────────────────────────────

    static LocalDate[] dates(String c, LocalDate today) {
        if (c.matches(".*(بعد بكره|بعد بكرا|day after tomorrow).*")) return single(today.plusDays(2), c);
        if (c.matches(".*(بكره|بكرا|غدا|tomorrow).*")) return single(today.plusDays(1), c);
        if (c.matches(".*(النهارده|النهاردا|اليوم|today).*") && !c.matches(".*\\d.*(يوم|day).*")) return single(today, c);
        if (c.matches(".*(الاسبوع الجاي|الاسبوع القادم|الاسبوع اللي جاي|next week).*")) {
            LocalDate sat = today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY));
            return new LocalDate[]{sat, sat.plusDays(6)};
        }
        Matcher shared = DATE_RANGE_SHARED_MONTH.matcher(c);
        if (shared.find()) {
            int month = MONTHS.get(shared.group(3));
            Integer year = shared.group(4) == null ? null : Integer.parseInt(shared.group(4));
            LocalDate a = date(Integer.parseInt(shared.group(1)), month, year, today);
            LocalDate b = date(Integer.parseInt(shared.group(2)), month, year, today);
            if (a == null || b == null) return null;
            if (b.isBefore(a)) b = b.plusYears(1);
            return new LocalDate[]{a, b};
        }
        List<LocalDate> found = new ArrayList<>();
        Matcher w = DATE_WORD.matcher(c);
        while (w.find()) {
            LocalDate d = date(Integer.parseInt(w.group(1)), MONTHS.get(w.group(2)), w.group(3) == null ? null : Integer.parseInt(w.group(3)), today);
            if (d != null) found.add(d);
        }
        if (found.isEmpty()) {
            Matcher n = DATE_NUM.matcher(c);
            while (n.find()) {
                Integer y = n.group(3) == null ? null : Integer.parseInt(n.group(3));
                if (y != null && y < 100) y += 2000;
                LocalDate d = date(Integer.parseInt(n.group(1)), Integer.parseInt(n.group(2)), y, today);
                if (d != null) found.add(d);
            }
        }
        if (found.isEmpty()) return null;
        LocalDate from = found.get(0), to = found.size() > 1 ? found.get(1) : from;
        if (found.size() == 1) return single(from, c);
        if (to.isBefore(from)) to = to.plusYears(1);
        return new LocalDate[]{from, to};
    }

    /** One day, or "for N days" starting that day. */
    private static LocalDate[] single(LocalDate d, String c) {
        Matcher n = Pattern.compile("(?:لمده|لمدة|for)\\s*(\\d{1,3})\\s*(?:ايام|يوم|days|day)").matcher(c);
        if (n.find()) {
            int k = Integer.parseInt(n.group(1));
            if (k >= 1 && k <= 366) return new LocalDate[]{d, d.plusDays(k - 1)};
        }
        return new LocalDate[]{d, d};
    }

    private static LocalDate date(int day, int month, Integer year, LocalDate today) {
        try {
            int y = year != null ? year : today.getYear();
            LocalDate d = LocalDate.of(y, month, day);
            if (year == null && d.isBefore(today)) d = d.plusYears(1);
            return d;
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /** Later commands win for the same setting; a later hours command removes those days from an earlier days-off. */
    static List<VoiceCommand> merge(List<VoiceCommand> in) {
        List<VoiceCommand> out = new ArrayList<>();
        for (var c : in) {
            switch (c.kind()) {
                case SLOT_MINUTES, FEE, ONLINE_DISCOUNT, ONLINE_BOOKING -> out.removeIf(x -> x.kind() == c.kind());
                default -> { }
            }
            out.add(c);
        }
        return out;
    }
}
