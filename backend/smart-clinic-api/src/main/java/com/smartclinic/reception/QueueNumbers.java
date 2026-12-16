package com.smartclinic.reception;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.patients.service.ClinicSequenceService;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/** Waiting-room numbers: 1, 2, 3… per clinic, starting again every day (clinic's time zone). */
@Component
public class QueueNumbers {
    private final ClinicSequenceService sequences;

    public QueueNumbers(ClinicSequenceService sequences) { this.sequences = sequences; }

    public int next(Appointment a) {
        ZoneId zone = ZoneId.of(a.getTimezone() == null || a.getTimezone().isBlank() ? "Africa/Cairo" : a.getTimezone());
        return (int) sequences.next(a.getClinicId(), "queue-" + LocalDate.now(zone));
    }
}
