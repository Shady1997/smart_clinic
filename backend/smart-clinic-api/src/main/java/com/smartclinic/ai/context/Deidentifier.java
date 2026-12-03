package com.smartclinic.ai.context;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Removes direct identifiers from text sent to external AI providers (blueprint 7.4): the patient's
 * names, phone numbers, e-mail addresses, national-ID-like numbers, record numbers and exact dates.
 * Dates become relative ("about 3 months ago"). Age is kept, capped at 90+.
 *
 * This reduces risk but is not perfect anonymisation of free text — which is why external use also
 * requires the organization's permission and the patient's explicit consent.
 */
public final class Deidentifier {
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![\\d\u0660-\u0669]|\\d\\.)[\\d\u0660-\u0669]{10,}(?![\\d\u0660-\u0669]|\\.\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w])\\+?[\\d\u0660-\u0669][\\d\u0660-\u0669 ()-]{7,}[\\d\u0660-\u0669](?![\\w])");
    private static final Pattern MRN = Pattern.compile("\\bMRN-?\\d+\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISO_DATE = Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\b");
    private static final Pattern DMY_DATE = Pattern.compile("\\b\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}\\b");

    private Deidentifier() {}

    public static String scrub(String text, List<String> patientNames) {
        if (text == null) return null;
        String s = EMAIL.matcher(text).replaceAll("[email]");
        s = MRN.matcher(s).replaceAll("[record-no]");
        s = LONG_NUMBER.matcher(s).replaceAll("[id]");
        s = ISO_DATE.matcher(s).replaceAll("[date]");
        s = DMY_DATE.matcher(s).replaceAll("[date]");
        s = PHONE.matcher(s).replaceAll("[phone]");
        if (patientNames != null) {
            for (String n : patientNames) {
                if (n == null || n.isBlank()) continue;
                for (String part : n.trim().split("\\s+")) {
                    if (part.length() < 3) continue;
                    s = s.replaceAll("(?iu)(?<![\\p{L}])" + Pattern.quote(part) + "(?![\\p{L}])", "[patient]");
                }
            }
        }
        return s;
    }

    /** "today", "about 3 weeks ago", "about 2 years ago". */
    public static String relative(Instant when, Instant now) {
        if (when == null) return "date unknown";
        long days = Duration.between(when, now).toDays();
        if (days < 1) return "today";
        if (days == 1) return "1 day ago";
        if (days < 14) return days + " days ago";
        if (days < 60) return "about " + (days / 7) + " weeks ago";
        if (days < 730) return "about " + (days / 30) + " months ago";
        return "about " + (days / 365) + " years ago";
    }

    public static String relative(LocalDate date, Instant now) {
        return date == null ? "date unknown" : relative(date.atStartOfDay(ZoneOffset.UTC).toInstant(), now);
    }

    public static String ageText(LocalDate dob, LocalDate today) {
        if (dob == null) return "unknown age";
        long years = ChronoUnit.YEARS.between(dob, today);
        if (years >= 90) return "90+ years";
        if (years >= 2) return years + " years";
        long months = ChronoUnit.MONTHS.between(dob, today);
        return months + " months";
    }
}
