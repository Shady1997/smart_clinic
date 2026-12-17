package com.smartclinic.reception;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.model.Digits;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Waiting room: numbers given at check-in (at the desk or by the patient scanning the QR code at the door), "call
 * next" for reception or the doctor, and the public board for the TV, with an estimated wait.
 */
@Service
public class QueueService {
    /** Used for the estimate when the clinic hasn't finished enough visits today to measure. */
    static final int DEFAULT_MINUTES_PER_PATIENT = 15;

    public record Entry(String appointmentId, int number, String patientName, String doctorId, String doctorName, Instant checkedInAt,
                        Instant calledAt, String room, int estimatedMinutes, AppointmentStatus status) {}
    public record Board(String clinicName, List<PublicEntry> nowServing, List<PublicEntry> waiting, int minutesPerPatient, Instant at) {}
    /** calledAt lets the TV announce a patient again when reception calls the same number twice. */
    public record PublicEntry(int number, String doctorName, String room, int estimatedMinutes, Instant calledAt) {}
    public record DisplayInfo(String token, String tvPath, String checkInPath) {}
    public record SelfCheckIn(int number, String doctorName, LocalTime time, int estimatedMinutes, int ahead) {}

    private final MongoTemplate mongo;
    private final ClinicRepository clinics;
    private final QueueNumbers numbers;
    private final AuditService audit;

    public QueueService(MongoTemplate mongo, ClinicRepository clinics, QueueNumbers numbers, AuditService audit) {
        this.mongo = mongo;
        this.clinics = clinics;
        this.numbers = numbers;
        this.audit = audit;
    }

    /** Staff view: everyone checked in today with their number, waiting or called. */
    public List<Entry> today(TenantContext ctx) {
        Clinic c = clinic(ctx.clinicId());
        return entries(c, todays(c, List.of(AppointmentStatus.CHECKED_IN)));
    }

    public Entry callNext(TenantContext ctx, String doctorId, String room) {
        Clinic c = clinic(ctx.clinicId());
        Criteria crit = dayCriteria(c).and("status").is(AppointmentStatus.CHECKED_IN).and("calledAt").exists(false).and("queueNumber").exists(true);
        if (doctorId != null && !doctorId.isBlank()) crit = crit.and("doctorId").is(doctorId);
        Appointment a = mongo.findOne(new Query(crit).with(Sort.by("queueNumber")).limit(1), Appointment.class);
        if (a == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Nobody is waiting.");
        return call(c, a, room);
    }

    /** Calls a specific patient (again, e.g. they didn't hear the first time). */
    public Entry call(TenantContext ctx, String appointmentId, String room) {
        Clinic c = clinic(ctx.clinicId());
        Appointment a = mongo.findOne(new Query(Criteria.where("_id").is(appointmentId).and("clinicId").is(c.getId())), Appointment.class);
        if (a == null || a.getStatus() != AppointmentStatus.CHECKED_IN) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Only checked-in patients can be called.");
        return call(c, a, room);
    }

    private Entry call(Clinic c, Appointment a, String room) {
        a.setCalledAt(Instant.now());
        if (room != null && !room.isBlank()) a.setRoom(room.strip().length() > 30 ? room.strip().substring(0, 30) : room.strip());
        mongo.save(a);
        audit.record("PATIENT_CALLED", "Appointment", a.getId(), AuditOutcome.SUCCESS, Map.of("number", a.getQueueNumber() == null ? 0 : a.getQueueNumber()));
        return entries(c, List.of(a)).get(0);
    }

    public DisplayInfo display(TenantContext ctx, boolean rotate) {
        ClinicDisplay d = mongo.findById(ctx.clinicId(), ClinicDisplay.class);
        if (d == null || rotate) {
            d = new ClinicDisplay();
            d.setClinicId(ctx.clinicId());
            d.setToken(Tokens.newToken());
            d.setCreatedAt(Instant.now());
            mongo.save(d);
            if (rotate) audit.record("DISPLAY_LINK_REPLACED", "Clinic", ctx.clinicId(), AuditOutcome.SUCCESS, Map.of());
        }
        return new DisplayInfo(d.getToken(), "/tv/" + d.getToken(), "/checkin/" + d.getToken());
    }

    /** The TV: numbers and doctors only. */
    public Board board(String token) {
        Clinic c = byToken(token);
        List<Entry> list = entries(c, todays(c, List.of(AppointmentStatus.CHECKED_IN, AppointmentStatus.COMPLETED)));
        Instant recent = Instant.now().minus(Duration.ofMinutes(20));
        // "Now serving": the latest call per doctor in the last 20 minutes.
        List<PublicEntry> serving = list.stream().filter(e -> e.calledAt() != null && e.calledAt().isAfter(recent))
                .collect(Collectors.groupingBy(e -> String.valueOf(e.doctorId()), Collectors.maxBy(Comparator.comparing(Entry::calledAt))))
                .values().stream().flatMap(Optional::stream).sorted(Comparator.comparing(Entry::calledAt).reversed())
                .map(e -> new PublicEntry(e.number(), e.doctorName(), e.room(), 0, e.calledAt())).toList();
        List<PublicEntry> waiting = list.stream().filter(e -> e.status() == AppointmentStatus.CHECKED_IN && e.calledAt() == null)
                .map(e -> new PublicEntry(e.number(), e.doctorName(), null, e.estimatedMinutes(), null)).limit(30).toList();
        return new Board(c.getName(), serving, waiting, minutesPerPatient(c), Instant.now());
    }

    /** The patient scans the QR code at the door and types their phone number. */
    public SelfCheckIn selfCheckIn(String token, String phone) {
        Clinic c = byToken(token);
        String digits = phone == null ? "" : Digits.toAscii(phone).replaceAll("[^0-9]", "");
        if (digits.length() < 9) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter the mobile number you booked with.");
        String tail = digits.substring(digits.length() - 9);
        Set<String> patientIds = mongo.find(new Query(Criteria.where("clinicId").is(c.getId()).and("status").is("ACTIVE")
                .and("demographics.phone").regex(java.util.regex.Pattern.quote(tail) + "$")), PatientClinicLink.class)
                .stream().map(PatientClinicLink::getPatientId).collect(Collectors.toSet());
        Appointment a = patientIds.isEmpty() ? null : mongo.findOne(new Query(dayCriteria(c).and("patientId").in(patientIds)
                .and("status").in(AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN)).with(Sort.by("startAt")).limit(1), Appointment.class);
        if (a == null) throw new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND, "No appointment today was found for this number. Please ask at reception.");
        if (a.getStatus() == AppointmentStatus.BOOKED) {
            a.setStatus(AppointmentStatus.CHECKED_IN);
            a.setCheckedInAt(Instant.now());
            a.setQueueNumber(numbers.next(a));
            mongo.save(a);
            audit.recordScoped(null, a.getOrganizationId(), c.getId(), "APPOINTMENT_SELF_CHECKED_IN", "Appointment", a.getId(), AuditOutcome.SUCCESS, Map.of());
        }
        ZoneId zone = zone(c);
        var entries = entries(c, todays(c, List.of(AppointmentStatus.CHECKED_IN)));
        var mine = entries.stream().filter(e -> e.appointmentId().equals(a.getId())).findFirst();
        int ahead = (int) entries.stream().filter(e -> e.calledAt() == null && Objects.equals(e.doctorId(), a.getDoctorId()) && e.number() < a.getQueueNumber()).count();
        return new SelfCheckIn(a.getQueueNumber(), a.getDoctorName(), LocalTime.ofInstant(a.getStartAt(), zone).withSecond(0).withNano(0),
                mine.map(Entry::estimatedMinutes).orElse(0), ahead);
    }

    /**
     * Estimated wait, per doctor: what is left of the patient being seen now, plus the patients ahead × that doctor's
     * average minutes per patient today — and never less than the time until the patient's own booked time.
     */
    List<Entry> entries(Clinic c, List<Appointment> list) {
        Instant now = Instant.now();
        Map<String, List<Instant>> calls = callsByDoctor(c);
        Map<String, Integer> aheadByDoctor = new HashMap<>();
        List<Appointment> sorted = list.stream().sorted(Comparator.comparing(a -> a.getQueueNumber() == null ? Integer.MAX_VALUE : a.getQueueNumber())).toList();
        List<Entry> out = new ArrayList<>();
        for (Appointment a : sorted) {
            int est = 0;
            if (a.getStatus() == AppointmentStatus.CHECKED_IN && a.getCalledAt() == null) {
                String doctor = String.valueOf(a.getDoctorId());
                List<Instant> doctorCalls = calls.getOrDefault(doctor, List.of());
                int per = perPatient(doctorCalls);
                int ahead = aheadByDoctor.merge(doctor, 1, Integer::sum) - 1;
                long sinceLastCall = doctorCalls.isEmpty() ? -1 : Duration.between(doctorCalls.getLast(), now).toMinutes();
                long untilBooked = a.getStartAt() == null ? 0 : Duration.between(now, a.getStartAt()).toMinutes();
                est = estimate(per, ahead, sinceLastCall, untilBooked);
            }
            out.add(new Entry(a.getId(), a.getQueueNumber() == null ? 0 : a.getQueueNumber(), a.getPatientName(), a.getDoctorId(), a.getDoctorName(),
                    a.getCheckedInAt(), a.getCalledAt(), a.getRoom(), est, a.getStatus()));
        }
        return out;
    }

    /**
     * @param per          that doctor's minutes per patient
     * @param ahead        patients waiting before this one for the same doctor
     * @param sinceLastCall minutes since the doctor called the patient now in the room (-1: nobody called yet)
     * @param untilBooked  minutes until this patient's booked time (negative when it has passed)
     */
    static int estimate(int per, int ahead, long sinceLastCall, long untilBooked) {
        long current = sinceLastCall < 0 ? 0 : Math.max(0, per - sinceLastCall); // what's left of the current consultation
        long queue = current + (long) ahead * per;
        return (int) Math.max(queue, Math.max(0, untilBooked));
    }

    /** Today's call times per doctor, oldest first. */
    private Map<String, List<Instant>> callsByDoctor(Clinic c) {
        Map<String, List<Instant>> out = new HashMap<>();
        for (Appointment a : mongo.find(new Query(dayCriteria(c).and("calledAt").ne(null)), Appointment.class)) {
            out.computeIfAbsent(String.valueOf(a.getDoctorId()), k -> new ArrayList<>()).add(a.getCalledAt());
        }
        out.values().forEach(l -> l.sort(Comparator.naturalOrder()));
        return out;
    }

    /**
     * Average gap between one doctor's consecutive calls today (needs 3 calls), ignoring breaks longer than an hour;
     * otherwise the default.
     */
    static int perPatient(List<Instant> calls) {
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < calls.size(); i++) {
            long m = Duration.between(calls.get(i - 1), calls.get(i)).toMinutes();
            if (m >= 1 && m <= 60) gaps.add(m);
        }
        if (gaps.size() < 2) return DEFAULT_MINUTES_PER_PATIENT;
        long avg = Math.round(gaps.stream().mapToLong(Long::longValue).average().orElse(DEFAULT_MINUTES_PER_PATIENT));
        return (int) Math.max(5, Math.min(60, avg));
    }

    /** For the TV header: the average over the clinic's doctors. */
    int minutesPerPatient(Clinic c) {
        var calls = callsByDoctor(c);
        if (calls.isEmpty()) return DEFAULT_MINUTES_PER_PATIENT;
        return (int) Math.round(calls.values().stream().mapToInt(QueueService::perPatient).average().orElse(DEFAULT_MINUTES_PER_PATIENT));
    }

    private List<Appointment> todays(Clinic c, List<AppointmentStatus> statuses) {
        return mongo.find(new Query(dayCriteria(c).and("status").in(statuses)), Appointment.class);
    }

    private Criteria dayCriteria(Clinic c) {
        ZoneId zone = zone(c);
        LocalDate today = LocalDate.now(zone);
        return Criteria.where("clinicId").is(c.getId()).and("startAt").gte(today.atStartOfDay(zone).toInstant()).lt(today.plusDays(1).atStartOfDay(zone).toInstant());
    }

    private Clinic byToken(String token) {
        ClinicDisplay d = token == null ? null : mongo.findOne(new Query(Criteria.where("token").is(token)), ClinicDisplay.class);
        if (d == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This screen link is no longer valid. Ask reception for the new one.");
        return clinic(d.getClinicId());
    }

    private Clinic clinic(String id) { return clinics.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "Clinic not found.")); }

    private static ZoneId zone(Clinic c) { return ZoneId.of(c.getTimezone() == null || c.getTimezone().isBlank() ? "Africa/Cairo" : c.getTimezone()); }
}
