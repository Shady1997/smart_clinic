package com.smartclinic.notifications.whatsapp;

import java.util.Map;
import java.util.Optional;

/** Turns a number as typed at the clinic ("0100 123 4567") into international digits ("201001234567"). */
public final class PhoneNumbers {
    static final Map<String, String> DIAL = Map.ofEntries(
            Map.entry("EG", "20"), Map.entry("SA", "966"), Map.entry("AE", "971"), Map.entry("KW", "965"), Map.entry("QA", "974"),
            Map.entry("BH", "973"), Map.entry("OM", "968"), Map.entry("JO", "962"), Map.entry("LB", "961"), Map.entry("MA", "212"),
            Map.entry("TN", "216"), Map.entry("DZ", "213"), Map.entry("IQ", "964"), Map.entry("LY", "218"), Map.entry("SD", "249"),
            Map.entry("PS", "970"), Map.entry("SY", "963"), Map.entry("YE", "967"));

    private PhoneNumbers() {}

    public static Optional<String> international(String phone, String countryCode) {
        if (phone == null) return Optional.empty();
        String p = toAsciiDigits(phone.trim());
        boolean plus = p.startsWith("+");
        String digits = p.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return Optional.empty();
        String out;
        if (plus) out = digits;
        else if (digits.startsWith("00")) out = digits.substring(2);
        else if (digits.startsWith("0")) {
            String dial = DIAL.get(countryCode == null ? "EG" : countryCode.toUpperCase());
            if (dial == null) return Optional.empty();
            out = dial + digits.substring(1);
        } else out = digits;
        return out.length() >= 8 && out.length() <= 15 ? Optional.of(out) : Optional.empty();
    }

    private static String toAsciiDigits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') b.append((char) ('0' + (c - '۰')));
            else b.append(c);
        }
        return b.toString();
    }
}
