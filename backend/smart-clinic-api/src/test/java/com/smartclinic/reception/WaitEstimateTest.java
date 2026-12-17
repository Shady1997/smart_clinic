package com.smartclinic.reception;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WaitEstimateTest {
    @Test
    void theNextPatientWaitsForWhatIsLeftOfTheCurrentVisit() {
        // Doctor takes 15 min per patient and called the current patient 5 min ago: next in line waits ~10 min.
        assertThat(QueueService.estimate(15, 0, 5, -30)).isEqualTo(10);
        // Two more ahead: 10 + 2 × 15.
        assertThat(QueueService.estimate(15, 2, 5, -30)).isEqualTo(40);
        // The current visit is running long: nothing left of it, but the queue still counts.
        assertThat(QueueService.estimate(15, 1, 40, -30)).isEqualTo(15);
        // Nobody called yet today.
        assertThat(QueueService.estimate(15, 0, -1, -10)).isZero();
    }

    @Test
    void neverEarlierThanTheBookedTime() {
        // Early arrival: booked in 45 minutes, only one patient ahead.
        assertThat(QueueService.estimate(15, 1, 5, 45)).isEqualTo(45);
    }

    @Test
    void minutesPerPatientIsPerDoctorAndSkipsBreaks() {
        Instant t = Instant.parse("2026-12-17T08:00:00Z");
        assertThat(QueueService.perPatient(List.of(t))).isEqualTo(QueueService.DEFAULT_MINUTES_PER_PATIENT);
        // 20, 20, then a 90-minute lunch (ignored), then 10 → average 17 (rounded from 16.7).
        assertThat(QueueService.perPatient(List.of(t, t.plusSeconds(1200), t.plusSeconds(2400), t.plusSeconds(7800), t.plusSeconds(8400))))
                .isEqualTo(17);
    }
}
