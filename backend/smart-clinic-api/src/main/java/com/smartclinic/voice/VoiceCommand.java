package com.smartclinic.voice;

import java.time.LocalDate;
import java.util.List;

/**
 * One change understood from what the doctor said. Nothing is applied by the server: the app shows the list,
 * the doctor ticks what is right and presses Apply (through the normal schedule and staff screens' API).
 */
public record VoiceCommand(Kind kind, List<String> days, String start, String end, LocalDate from, LocalDate to,
                           Integer minutes, Long amountMajor, Integer percent, String email, String role, Boolean on) {
    public enum Kind {
        /** Working hours on these days (replaces those days' hours). */
        SET_HOURS,
        /** No work on these days. */
        DAYS_OFF,
        /** Vacation between two dates (inclusive). */
        TIME_OFF,
        /** Length of an appointment. */
        SLOT_MINUTES,
        /** Consultation fee in the clinic's currency (major units). */
        FEE,
        /** Discount for booking online, %. */
        ONLINE_DISCOUNT,
        /** Patients can / can't book online. */
        ONLINE_BOOKING,
        /** Invite someone to the clinic. */
        INVITE
    }

    static VoiceCommand hours(List<String> days, String start, String end) {
        return new VoiceCommand(Kind.SET_HOURS, days, start, end, null, null, null, null, null, null, null, null);
    }
    static VoiceCommand daysOff(List<String> days) {
        return new VoiceCommand(Kind.DAYS_OFF, days, null, null, null, null, null, null, null, null, null, null);
    }
    static VoiceCommand timeOff(LocalDate from, LocalDate to) {
        return new VoiceCommand(Kind.TIME_OFF, null, null, null, from, to, null, null, null, null, null, null);
    }
    static VoiceCommand slot(int minutes) {
        return new VoiceCommand(Kind.SLOT_MINUTES, null, null, null, null, null, minutes, null, null, null, null, null);
    }
    static VoiceCommand fee(long amount) {
        return new VoiceCommand(Kind.FEE, null, null, null, null, null, null, amount, null, null, null, null);
    }
    static VoiceCommand discount(int percent) {
        return new VoiceCommand(Kind.ONLINE_DISCOUNT, null, null, null, null, null, null, null, percent, null, null, null);
    }
    static VoiceCommand onlineBooking(boolean on) {
        return new VoiceCommand(Kind.ONLINE_BOOKING, null, null, null, null, null, null, null, null, null, null, on);
    }
    static VoiceCommand invite(String email, String role) {
        return new VoiceCommand(Kind.INVITE, null, null, null, null, null, null, null, null, email, role, null);
    }
}
