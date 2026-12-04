package com.smartclinic.appointments;

import com.smartclinic.appointments.domain.DoctorSchedule;
import com.smartclinic.appointments.service.SlotGenerator;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SlotGeneratorTest {
    static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    static DoctorSchedule schedule(int slotMinutes, DayOfWeek day, String start, String end) {
        var s = new DoctorSchedule();
        s.setSlotMinutes(slotMinutes);
        var b = new DoctorSchedule.WeeklyBlock();
        b.setDay(day);
        b.setStart(LocalTime.parse(start));
        b.setEnd(LocalTime.parse(end));
        s.getWeekly().add(b);
        return s;
    }

    static List<LocalTime> localStarts(List<SlotGenerator.Window> w) {
        return w.stream().map(x -> x.start().atZone(CAIRO).toLocalTime()).toList();
    }

    @Test
    void slotsFillTheBlockAndNeverRunPastItsEnd() {
        var monday = LocalDate.of(2026, 12, 7);
        var w = SlotGenerator.candidates(schedule(20, DayOfWeek.MONDAY, "09:00", "10:10"), monday, monday, CAIRO, null, null);
        assertThat(localStarts(w)).containsExactly(LocalTime.of(9, 0), LocalTime.of(9, 20), LocalTime.of(9, 40));
        assertThat(w.get(0).end()).isEqualTo(w.get(0).start().plus(Duration.ofMinutes(20)));
    }

    @Test
    void blockEndingJustBeforeMidnightDoesNotWrap() {
        var monday = LocalDate.of(2026, 12, 7);
        var w = SlotGenerator.candidates(schedule(30, DayOfWeek.MONDAY, "23:00", "23:59"), monday, monday, CAIRO, null, null);
        assertThat(localStarts(w)).containsExactly(LocalTime.of(23, 0));   // 23:30–00:00 would exceed 23:59
    }

    @Test
    void blockEndingAtMidnightRunsUntil12Am() {
        var monday = LocalDate.of(2026, 12, 7);
        var w = SlotGenerator.candidates(schedule(60, DayOfWeek.MONDAY, "18:00", "00:00"), monday, monday, CAIRO, null, null);
        assertThat(localStarts(w)).containsExactly(LocalTime.of(18, 0), LocalTime.of(19, 0), LocalTime.of(20, 0),
                LocalTime.of(21, 0), LocalTime.of(22, 0), LocalTime.of(23, 0));
        assertThat(w.get(5).end().atZone(CAIRO).toLocalDateTime()).isEqualTo(LocalDateTime.of(2026, 12, 8, 0, 0));
    }

    @Test
    void onlyMatchingWeekdaysTimeOffAndBookingWindowApply() {
        var s = schedule(60, DayOfWeek.MONDAY, "09:00", "11:00");
        var off = new DoctorSchedule.TimeOff();
        off.setFrom(LocalDate.of(2026, 12, 14));
        off.setTo(LocalDate.of(2026, 12, 14));
        s.getTimeOff().add(off);
        var w = SlotGenerator.candidates(s, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 28), CAIRO, null, LocalDate.of(2026, 12, 22));
        assertThat(w.stream().map(x -> x.start().atZone(CAIRO).toLocalDate()).distinct().toList())
                .containsExactly(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 21));   // 14th is time off; 28th is after the window
    }

    @Test
    void earliestStartRemovesPastAndShortNoticeSlots() {
        var monday = LocalDate.of(2026, 12, 7);
        Instant earliest = ZonedDateTime.of(monday, LocalTime.of(9, 30), CAIRO).toInstant();
        var w = SlotGenerator.candidates(schedule(30, DayOfWeek.MONDAY, "09:00", "11:00"), monday, monday, CAIRO, earliest, null);
        assertThat(localStarts(w)).containsExactly(LocalTime.of(9, 30), LocalTime.of(10, 0), LocalTime.of(10, 30));
    }

    @Test
    void daylightSavingGapProducesNoDuplicateSlots() {
        // Egypt moves clocks from 00:00 to 01:00 on the last Friday of April (24 April 2026).
        var friday = LocalDate.of(2026, 4, 24);
        var w = SlotGenerator.candidates(schedule(30, DayOfWeek.FRIDAY, "00:00", "02:00"), friday, friday, CAIRO, null, null);
        assertThat(w.stream().map(SlotGenerator.Window::start).distinct().count()).isEqualTo((long) w.size());
        assertThat(localStarts(w)).containsExactly(LocalTime.of(1, 0), LocalTime.of(1, 30));
    }

    @Test
    void busyIntervalsRemoveOverlappingSlots() {
        var monday = LocalDate.of(2026, 12, 7);
        var w = SlotGenerator.candidates(schedule(30, DayOfWeek.MONDAY, "09:00", "11:00"), monday, monday, CAIRO, null, null);
        Instant busyStart = ZonedDateTime.of(monday, LocalTime.of(9, 45), CAIRO).toInstant();
        var free = SlotGenerator.free(w, List.of(new SlotGenerator.Busy(busyStart, busyStart.plus(Duration.ofMinutes(30)))));
        assertThat(localStarts(free)).containsExactly(LocalTime.of(9, 0), LocalTime.of(10, 30));
    }

    @Test
    void noScheduleMeansNoSlots() {
        assertThat(SlotGenerator.candidates(new DoctorSchedule(), LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8), CAIRO, null, null)).isEmpty();
        assertThat(SlotGenerator.candidates(null, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8), CAIRO, null, null)).isEmpty();
    }
}
