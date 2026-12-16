package com.smartclinic.automation;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.invoicing.PatientInvoice;
import com.smartclinic.ops.lock.LeaseLock;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.tenancy.domain.Clinic;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;

/**
 * Time-based triggers, checked every hour (one API copy at a time) between 08:00 and 20:00 clinic time, so nobody
 * gets a message at night. Each subject fires once per rule (the run log's unique key).
 */
@Component
public class AutomationScheduler {
    private final MongoTemplate mongo;
    private final LeaseLock lock;
    private final ApplicationEventPublisher events;

    public AutomationScheduler(MongoTemplate mongo, LeaseLock lock, ApplicationEventPublisher events) {
        this.mongo = mongo;
        this.lock = lock;
        this.events = events;
    }

    @Scheduled(cron = "${app.automation.scan-cron:0 5 * * * *}")
    public void hourly() {
        lock.runExclusively("automation-scan", Duration.ofMinutes(30), () -> scan(Instant.now()));
    }

    void scan(Instant now) {
        var timeRules = mongo.find(new Query(Criteria.where("active").is(true).and("trigger").in(
                AutomationTrigger.INVOICE_OVERDUE, AutomationTrigger.PATIENT_BIRTHDAY, AutomationTrigger.NO_VISIT_FOR_DAYS)), AutomationRule.class);
        Map<String, List<AutomationRule>> byClinic = new HashMap<>();
        timeRules.forEach(r -> byClinic.computeIfAbsent(r.getClinicId(), k -> new ArrayList<>()).add(r));
        for (var e : byClinic.entrySet()) {
            Clinic c = mongo.findById(e.getKey(), Clinic.class);
            if (c == null) continue;
            ZoneId zone = ZoneId.of(c.getTimezone() == null || c.getTimezone().isBlank() ? "Africa/Cairo" : c.getTimezone());
            ZonedDateTime local = now.atZone(zone);
            if (local.getHour() < 8 || local.getHour() >= 20) continue;
            LocalDate today = local.toLocalDate();
            Set<AutomationTrigger> kinds = EnumSet.noneOf(AutomationTrigger.class);
            Set<Integer> overdueDays = new TreeSet<>(), recallDays = new TreeSet<>();
            for (var r : e.getValue()) {
                kinds.add(r.getTrigger());
                if (r.getTrigger() == AutomationTrigger.INVOICE_OVERDUE && r.getDays() != null) overdueDays.add(r.getDays());
                if (r.getTrigger() == AutomationTrigger.NO_VISIT_FOR_DAYS && r.getDays() != null) recallDays.add(r.getDays());
            }
            if (kinds.contains(AutomationTrigger.PATIENT_BIRTHDAY)) birthdays(c, today);
            for (int d : overdueDays) overdue(c, today, d);
            for (int d : recallDays) recall(c, zone, today, d);
        }
    }

    private void birthdays(Clinic c, LocalDate today) {
        var links = mongo.find(new Query(Criteria.where("clinicId").is(c.getId()).and("status").is("ACTIVE").and("dateOfBirth").ne(null)), PatientClinicLink.class);
        for (var l : links) {
            LocalDate dob = l.getDateOfBirth();
            boolean leapBaby = dob.getMonth() == Month.FEBRUARY && dob.getDayOfMonth() == 29 && !today.isLeapYear();
            if ((dob.getMonth() == today.getMonth() && dob.getDayOfMonth() == today.getDayOfMonth())
                    || (leapBaby && today.getMonth() == Month.FEBRUARY && today.getDayOfMonth() == 28)) {
                publish(AutomationTrigger.PATIENT_BIRTHDAY, c, l.getPatientId(), "bday:" + l.getPatientId() + ":" + today.getYear(), Map.of());
            }
        }
    }

    private void overdue(Clinic c, LocalDate today, int days) {
        var list = mongo.find(new Query(Criteria.where("clinicId").is(c.getId())
                .and("status").in(PatientInvoice.Status.ISSUED, PatientInvoice.Status.PARTIALLY_PAID)
                .and("dueDate").is(today.minusDays(days))), PatientInvoice.class);
        for (var inv : list) {
            publish(AutomationTrigger.INVOICE_OVERDUE, c, inv.getPatientId(), "inv:" + inv.getId() + ":" + days,
                    Map.of("invoiceNumber", String.valueOf(inv.getNumber())));
        }
    }

    private void recall(Clinic c, ZoneId zone, LocalDate today, int days) {
        LocalDate day = today.minusDays(days);
        Instant from = day.atStartOfDay(zone).toInstant(), to = day.plusDays(1).atStartOfDay(zone).toInstant();
        var completed = mongo.find(new Query(Criteria.where("clinicId").is(c.getId()).and("status").is(AppointmentStatus.COMPLETED)
                .and("startAt").gte(from).lt(to)), Appointment.class);
        for (var a : completed) {
            boolean later = mongo.exists(new Query(Criteria.where("clinicId").is(c.getId()).and("patientId").is(a.getPatientId())
                    .and("startAt").gte(to).and("status").in(AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN, AppointmentStatus.COMPLETED,
                            AppointmentStatus.PENDING_PAYMENT)), Appointment.class);
            if (!later) publish(AutomationTrigger.NO_VISIT_FOR_DAYS, c, a.getPatientId(), "recall:" + a.getPatientId() + ":" + day + ":" + days,
                    Map.of("doctor", Objects.toString(a.getDoctorName(), ""), "doctorId", Objects.toString(a.getDoctorId(), "")));
        }
    }

    private void publish(AutomationTrigger t, Clinic c, String patientId, String key, Map<String, String> values) {
        events.publishEvent(new ClinicEvent(t, c.getOrganizationId(), c.getId(), patientId, key, values));
    }
}
