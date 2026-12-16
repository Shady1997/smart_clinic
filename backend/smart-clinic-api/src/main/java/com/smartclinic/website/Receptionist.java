package com.smartclinic.website;

import com.smartclinic.catalog.ServiceItem;
import com.smartclinic.profiles.PublicViews;

import java.text.Normalizer;
import java.util.*;

/**
 * The website assistant's answers, from the clinic's own published facts only: hours, prices, doctors, address,
 * contact and booking. It never answers medical questions — those get a call-back offer (and an emergency number
 * when the words sound urgent). Deterministic and rule-based on purpose: it can't invent anything. Pure; unit-tested.
 */
public final class Receptionist {
    public enum Intent { EMERGENCY, MEDICAL, HOURS, PRICE, BOOK, LOCATION, CONTACT, DOCTORS, GREETING, FAQ, UNKNOWN }
    public enum Action { NONE, BOOK, ASK_CALLBACK }
    public record Reply(Intent intent, String text, Action action, List<String> suggestions) {}

    private static final List<String> EMERGENCY = List.of("chest pain", "can't breathe", "cannot breathe", "unconscious", "fainted", "stroke", "severe bleeding",
            "الم في الصدر", "الم بالصدر", "ضيق تنفس", "مش قادر اتنفس", "اغماء", "اغمي", "نزيف شديد", "جلطه");
    private static final List<String> MEDICAL = List.of("pain", "hurt", "ache", "symptom", "fever", "bleed", "rash", "medicine", "medication", "drug", "dose",
            "pill", "treatment", "diagnos", "pregnan", "should i take", "is it normal", "infection", "cough",
            "الم", "وجع", "حراره", "سخونيه", "نزيف", "دواء", "دوا", "علاج", "جرعه", "اعراض", "تشخيص", "حامل", "طفح", "كحه", "التهاب", "صداع");
    private static final List<String> HOURS = List.of("hour", "open", "close", "timing", "time", "when", "working", "today", "friday",
            "مواعيد", "ساعات", "مفتوح", "تفتح", "امتي", "متي", "الشغل", "النهارده", "الجمعه");
    private static final List<String> PRICE = List.of("price", "cost", "fee", "how much", "charge", "سعر", "بكام", "تكلفه", "كام", "الكشف", "فلوس", "اسعار");
    private static final List<String> BOOK = List.of("book", "appointment", "reserve", "slot", "حجز", "احجز", "ميعاد", "موعد");
    private static final List<String> LOCATION = List.of("where", "address", "location", "map", "direction", "عنوان", "فين", "مكان", "لوكيشن", "الطريق");
    private static final List<String> CONTACT = List.of("phone", "call", "number", "whatsapp", "contact", "email", "رقم", "تليفون", "اتصل", "واتس", "تواصل");
    private static final List<String> DOCTORS = List.of("doctor", "dr", "specialist", "physician", "دكتور", "طبيب", "دكتوره", "اخصائي", "استشاري");
    private static final List<String> GREETING = List.of("hello", "hi", "hey", "good morning", "good evening", "salam", "اهلا", "السلام", "مرحبا", "صباح", "مساء");

    private Receptionist() {}

    public static Reply answer(String message, PublicViews.PublicClinicPage clinic, List<ServiceItem> services, boolean showPrices) {
        boolean ar = arabic(message);
        String m = normalize(message);
        Intent intent = intent(m);
        List<String> menu = ar ? List.of("المواعيد", "الأسعار", "الأطباء", "العنوان", "احجز موعد") : List.of("Opening hours", "Prices", "Doctors", "Address", "Book");
        return switch (intent) {
            case EMERGENCY -> new Reply(intent, ar
                    ? "إذا كانت حالة طارئة اتصل بالإسعاف فورًا على 123 أو توجه لأقرب طوارئ. لا يمكنني تقديم نصيحة طبية هنا."
                    : "If this is an emergency, call an ambulance now on 123 or go to the nearest emergency department. I can't give medical advice here.",
                    Action.NONE, List.of());
            case MEDICAL -> new Reply(intent, ar
                    ? "لا يمكنني الإجابة على الأسئلة الطبية هنا — الطبيب هو من يقيّم حالتك. اترك رقمك وسيتصل بك فريق العيادة، أو احجز موعدًا."
                    : "I can't answer medical questions here — a doctor needs to look at this. Leave your number and the clinic will call you, or book a visit.",
                    Action.ASK_CALLBACK, ar ? List.of("احجز موعد") : List.of("Book"));
            case HOURS -> new Reply(intent, hours(clinic, ar), Action.NONE, menu);
            case PRICE -> new Reply(intent, prices(m, clinic, services, showPrices, ar), Action.NONE, menu);
            case BOOK -> new Reply(intent, clinic.doctors().stream().anyMatch(PublicViews.PublicDoctor::bookable)
                    ? (ar ? "يمكنك اختيار الطبيب والوقت المناسب مباشرة:" : "You can choose the doctor and a free time right here:")
                    : (ar ? "الحجز عبر الإنترنت غير متاح حاليًا. " : "Online booking isn't open at the moment. ") + contact(clinic, ar),
                    clinic.doctors().stream().anyMatch(PublicViews.PublicDoctor::bookable) ? Action.BOOK : Action.NONE, menu);
            case LOCATION -> new Reply(intent, location(clinic, ar), Action.NONE, menu);
            case CONTACT -> new Reply(intent, contact(clinic, ar), Action.NONE, menu);
            case DOCTORS -> new Reply(intent, doctors(clinic, ar), Action.NONE, menu);
            case GREETING -> new Reply(intent, ar ? "أهلًا بك في " + clinic.name() + "! كيف أساعدك؟" : "Welcome to " + clinic.name() + "! How can I help?", Action.NONE, menu);
            case UNKNOWN, FAQ -> new Reply(intent, ar ? "يمكنني مساعدتك في المواعيد والأسعار والأطباء والعنوان والحجز. لأي سؤال آخر اترك رقمك وسنتصل بك."
                    : "I can help with opening hours, prices, doctors, the address and booking. For anything else, leave your number and we'll call you.",
                    Action.ASK_CALLBACK, menu);
        };
    }

    static Intent intent(String m) {
        if (hasAny(m, EMERGENCY)) return Intent.EMERGENCY;
        if (hasAny(m, MEDICAL)) return Intent.MEDICAL;
        if (hasAny(m, PRICE)) return Intent.PRICE;
        if (hasAny(m, BOOK)) return Intent.BOOK;
        if (hasAny(m, HOURS)) return Intent.HOURS;
        if (hasAny(m, LOCATION)) return Intent.LOCATION;
        if (hasAny(m, CONTACT)) return Intent.CONTACT;
        if (hasAny(m, DOCTORS)) return Intent.DOCTORS;
        if (hasAny(m, GREETING)) return Intent.GREETING;
        return Intent.UNKNOWN;
    }

    private static String hours(PublicViews.PublicClinicPage c, boolean ar) {
        StringBuilder sb = new StringBuilder();
        for (var d : c.doctors()) {
            if (d.hours() == null || d.hours().isEmpty()) continue;
            sb.append("• ").append(d.name()).append(": ");
            Map<String, List<String>> byDay = new LinkedHashMap<>();
            for (var h : d.hours()) byDay.computeIfAbsent(dayName(h.day(), ar), k -> new ArrayList<>()).add(h.start() + "–" + h.end());
            sb.append(String.join(ar ? "، " : ", ", byDay.entrySet().stream().map(e -> e.getKey() + " " + String.join(" / ", e.getValue())).toList())).append('\n');
        }
        if (c.workingHoursNote() != null && !c.workingHoursNote().isBlank()) sb.append(c.workingHoursNote()).append('\n');
        if (sb.isEmpty()) return (ar ? "للاستفسار عن المواعيد: " : "For opening hours: ") + contact(c, ar);
        return (ar ? "مواعيد العمل:\n" : "Opening hours:\n") + sb.toString().strip();
    }

    private static String prices(String m, PublicViews.PublicClinicPage c, List<ServiceItem> services, boolean showPrices, boolean ar) {
        if (!showPrices) return (ar ? "للاستفسار عن الأسعار: " : "For prices, please contact the clinic: ") + contact(c, ar);
        List<String> lines = new ArrayList<>();
        for (var s : services) {
            if (!s.isActive()) continue;
            String name = ar && s.getNameAr() != null ? s.getNameAr() : s.getName();
            boolean asked = m.contains(normalize(s.getName()).strip()) || (s.getNameAr() != null && m.contains(normalize(s.getNameAr()).strip()));
            if (asked) return name + ": " + money(s.getPriceMinor(), c.currency(), ar);
            if (lines.size() < 6) lines.add("• " + name + ": " + money(s.getPriceMinor(), c.currency(), ar));
        }
        for (var d : c.doctors()) {
            if (d.feeMinor() > 0 && lines.size() < 8) lines.add("• " + (ar ? "كشف " : "Consultation — ") + d.name() + ": " + money(d.feeMinor(), c.currency(), ar)
                    + (d.onlineDiscountPercent() > 0 ? (ar ? " (أقل عند الحجز أونلاين)" : " (less when booked online)") : ""));
        }
        if (lines.isEmpty()) return (ar ? "للاستفسار عن الأسعار: " : "For prices, please contact the clinic: ") + contact(c, ar);
        return (ar ? "الأسعار:\n" : "Prices:\n") + String.join("\n", lines);
    }

    private static String location(PublicViews.PublicClinicPage c, boolean ar) {
        String addr = String.join(ar ? "، " : ", ", java.util.stream.Stream.of(c.street(), c.area(), c.city()).filter(x -> x != null && !x.isBlank()).toList());
        StringBuilder sb = new StringBuilder(addr.isEmpty() ? c.name() : addr);
        if (c.addressNote() != null && !c.addressNote().isBlank()) sb.append(" — ").append(c.addressNote());
        if (c.mapUrl() != null && !c.mapUrl().isBlank()) sb.append('\n').append(c.mapUrl());
        return sb.toString();
    }

    private static String contact(PublicViews.PublicClinicPage c, boolean ar) {
        List<String> parts = new ArrayList<>();
        if (c.phone() != null && !c.phone().isBlank()) parts.add((ar ? "هاتف: " : "Phone: ") + c.phone());
        if (c.whatsapp() != null && !c.whatsapp().isBlank()) parts.add((ar ? "واتساب: " : "WhatsApp: ") + c.whatsapp());
        return parts.isEmpty() ? (ar ? "اترك رقمك وسنتصل بك." : "Leave your number and we'll call you.") : String.join(" · ", parts);
    }

    private static String doctors(PublicViews.PublicClinicPage c, boolean ar) {
        if (c.doctors().isEmpty()) return contact(c, ar);
        List<String> lines = new ArrayList<>();
        for (var d : c.doctors()) lines.add("• " + (d.title() == null ? "" : d.title() + " ") + d.name() + (d.headline() == null ? "" : " — " + d.headline()));
        return (ar ? "أطباؤنا:\n" : "Our doctors:\n") + String.join("\n", lines);
    }

    private static String dayName(String day, boolean ar) {
        if (!ar || day == null) return day == null ? "" : day.charAt(0) + day.substring(1, Math.min(3, day.length())).toLowerCase(Locale.ROOT);
        return switch (day) {
            case "SATURDAY" -> "السبت"; case "SUNDAY" -> "الأحد"; case "MONDAY" -> "الاثنين"; case "TUESDAY" -> "الثلاثاء";
            case "WEDNESDAY" -> "الأربعاء"; case "THURSDAY" -> "الخميس"; case "FRIDAY" -> "الجمعة"; default -> day;
        };
    }

    static String money(long minor, String currency, boolean ar) {
        String amount = minor % 100 == 0 ? String.valueOf(minor / 100) : String.format(Locale.ROOT, "%.2f", minor / 100.0);
        String cur = currency == null ? "" : currency;
        if (ar && "EGP".equals(cur)) return amount + " جنيه";
        return amount + " " + cur;
    }

    static boolean arabic(String s) { return s != null && s.codePoints().anyMatch(c -> c >= 0x0600 && c <= 0x06FF); }

    /** Lower case, no Arabic diacritics, one form of alef/ya/ta marbuta, Arabic digits to ASCII. */
    static String normalize(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[\\u064B-\\u0652\\u0640]", "")
                .replaceAll("[أإآ]", "ا").replace('ى', 'ي').replace('ة', 'ه').replace("’", "'");
        StringBuilder sb = new StringBuilder();
        for (char ch : t.toCharArray()) sb.append(ch >= '٠' && ch <= '٩' ? (char) ('0' + (ch - '٠')) : ch);
        return " " + sb.toString().replaceAll("[^\\p{L}\\p{N}' ]", " ").replaceAll("\\s+", " ") + " ";
    }

    private static boolean hasAny(String m, List<String> words) {
        return words.stream().anyMatch(w -> {
            String n = normalize(w).strip();
            return n.length() <= 3 ? m.contains(" " + n + " ") : m.contains(n);
        });
    }

}
