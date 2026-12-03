package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Sends the reminder scheduled at booking time. Skips itself if the appointment was cancelled,
 * marked no-show, already seen, or moved to another time (a new reminder was scheduled for that).
 */
@Component
public class AppointmentReminderJob implements JobHandler {
    public static final String TYPE = "APPOINTMENT_REMINDER";

    private final AppointmentRepository appointments;
    private final AppointmentNotifier notifier;

    public AppointmentReminderJob(AppointmentRepository appointments, AppointmentNotifier notifier) {
        this.appointments = appointments;
        this.notifier = notifier;
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) {
        var a = appointments.findByIdAndClinicId(job.getPayload().get("appointmentId"), job.getClinicId()).orElse(null);
        if (a == null) return;
        boolean stillOn = a.getStatus() == AppointmentStatus.BOOKED || a.getStatus() == AppointmentStatus.CHECKED_IN;
        boolean sameTime = String.valueOf(a.getStartAt().getEpochSecond()).equals(job.getPayload().get("startEpoch"));
        if (!stillOn || !sameTime || a.getStartAt().isBefore(Instant.now())) return;
        notifier.remind(a);
    }
}
