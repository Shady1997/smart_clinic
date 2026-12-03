package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.DoctorSchedule;

import java.time.*;
import java.util.*;

/**
 * Turns a doctor's weekly schedule into concrete bookable time windows. Pure and unit-tested:
 * - slots never run past the end of their working block (minutes-of-day arithmetic, no midnight wrap);
 * - days inside time off are skipped;
 * - local times that don't exist on a daylight-saving change day are skipped (no duplicated slots);
 * - slots starting before {@code earliest} or on days after {@code lastAllowed} are left out.
 */
public final class SlotGenerator {
    public record Window(Instant start, Instant end) {}
    public record Busy(Instant start, Instant end) {}

    private SlotGenerator() {}

    public static List<Window> candidates(DoctorSchedule schedule, LocalDate from, LocalDate to, ZoneId zone, Instant earliest, LocalDate lastAllowed) {
        List<Window> out = new ArrayList<>();
        if (schedule == null || schedule.getWeekly() == null || schedule.getWeekly().isEmpty()) return out;
        int slot = schedule.getSlotMinutes();
        if (slot <= 0) return out;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (lastAllowed != null && d.isAfter(lastAllowed)) break;
            final LocalDate day = d;
            if (schedule.getTimeOff() != null && schedule.getTimeOff().stream()
                    .anyMatch(o -> !day.isBefore(o.getFrom()) && !day.isAfter(o.getTo()))) continue;
            var blocks = schedule.getWeekly().stream().filter(b -> b.getDay() == day.getDayOfWeek())
                    .sorted(Comparator.comparing(DoctorSchedule.WeeklyBlock::getStart)).toList();
            for (var b : blocks) {
                int startMin = b.getStart().toSecondOfDay() / 60;
                int endMin = b.getEnd().toSecondOfDay() / 60;
                for (int m = startMin; m + slot <= endMin; m += slot) {
                    LocalTime t = LocalTime.of(m / 60, m % 60);
                    ZonedDateTime zdt = ZonedDateTime.of(day, t, zone);
                    if (!zdt.toLocalTime().equals(t)) continue; // falls in a daylight-saving gap
                    Instant start = zdt.toInstant();
                    if (earliest != null && start.isBefore(earliest)) continue;
                    out.add(new Window(start, start.plus(Duration.ofMinutes(slot))));
                }
            }
        }
        return out;
    }

    /** Removes windows overlapping any busy interval (appointments in any clinic), sorted by start. */
    public static List<Window> free(List<Window> candidates, List<Busy> busy) {
        return candidates.stream()
                .filter(s -> busy.stream().noneMatch(a -> a.start().isBefore(s.end()) && a.end().isAfter(s.start())))
                .sorted(Comparator.comparing(Window::start))
                .toList();
    }
}
