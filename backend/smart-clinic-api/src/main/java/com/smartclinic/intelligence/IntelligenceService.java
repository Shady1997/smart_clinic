package com.smartclinic.intelligence;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.domain.DoctorSchedule;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Clinic intelligence from the clinic's own appointments: when patients come, how full each doctor's hours are,
 * who is likely to miss their next appointment (a transparent estimate from past behaviour, with the reasons
 * shown), and how many new patients come back.
 */
@Service
public class IntelligenceService {
    public enum Level { LOW, MEDIUM, HIGH }
    public record Factor(String code, String value) {}
    public record Risk(String appointmentId, Instant startAt, String patientId, String patientName, String doctorName, int percent, Level level, List<Factor> factors) {}
    public record Utilisation(String doctorId, String doctorName, long availableMinutes, long bookedMinutes, long seenMinutes, Double percent, long noShows) {}
    public record Cohort(String month, int newPatients, Double back30, Double back90, Double back180) {}
    public record Lapsed(String patientId, String name, String condition, LocalDate lastVisit) {}
    public record Report(int days, int appointments, Double noShowRate, int[][] demand, List<Utilisation> utilisation, List<Risk> risks,
                         List<Cohort> retention, int activePatients, List<Lapsed> lapsedChronic) {}

    static final double PRIOR_WEIGHT = 2;

    private final MongoTemplate mongo;
    private final ClinicRepository clinics;

    public IntelligenceService(MongoTemplate mongo, ClinicRepository clinics) {
        this.mongo = mongo;
        this.clinics = clinics;
    }

    public Report report(TenantContext ctx, int days) {
        int d = Math.max(7, Math.min(days, 365));
        ZoneId zone = zone(ctx.clinicId());
        Instant now = Instant.now(), from = now.minus(d, ChronoUnit.DAYS);
        List<Appointment> past = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("startAt").gte(now.minus(400, ChronoUnit.DAYS)).lt(now))
                .with(Sort.by("startAt")).limit(100_000), Appointment.class);
        List<Appointment> period = past.stream().filter(a -> !a.getStartAt().isBefore(from)).toList();
        List<Appointment> upcoming = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(AppointmentStatus.BOOKED)
                .and("startAt").gte(now).lt(now.plus(7, ChronoUnit.DAYS))).with(Sort.by("startAt")).limit(2000), Appointment.class);
        List<DoctorSchedule> schedules = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId())), DoctorSchedule.class);

        long attended = period.stream().filter(IntelligenceService::kept).count(), missed = period.stream().filter(a -> a.getStatus() == AppointmentStatus.NO_SHOW).count();
        Double rate = attended + missed == 0 ? null : round1(100.0 * missed / (attended + missed));
        return new Report(d, period.size(), rate, demand(period, zone), utilisation(period, schedules, zone, from, now), risks(past, upcoming, zone),
                retention(past, zone, now), (int) past.stream().filter(a -> a.getStatus() == AppointmentStatus.COMPLETED && a.getStartAt().isAfter(now.minus(180, ChronoUnit.DAYS)))
                .map(Appointment::getPatientId).filter(Objects::nonNull).distinct().count(), lapsed(ctx, past, now, zone));
    }

    static boolean kept(Appointment a) { return a.getStatus() == AppointmentStatus.COMPLETED || a.getStatus() == AppointmentStatus.CHECKED_IN; }

    /** Appointments (not cancelled) by weekday (Monday = 0) and hour, in clinic time. */
    static int[][] demand(List<Appointment> list, ZoneId zone) {
        int[][] grid = new int[7][24];
        for (Appointment a : list) {
            if (a.getStatus() == AppointmentStatus.CANCELLED || a.getStatus() == AppointmentStatus.PENDING_PAYMENT) continue;
            ZonedDateTime t = a.getStartAt().atZone(zone);
            grid[t.getDayOfWeek().getValue() - 1][t.getHour()]++;
        }
        return grid;
    }

    static List<Utilisation> utilisation(List<Appointment> list, List<DoctorSchedule> schedules, ZoneId zone, Instant from, Instant to) {
        Map<String, String> names = new HashMap<>();
        Map<String, long[]> sums = new LinkedHashMap<>(); // booked, seen, noShows
        for (Appointment a : list) {
            if (a.getDoctorId() == null || a.getStatus() == AppointmentStatus.CANCELLED || a.getStatus() == AppointmentStatus.PENDING_PAYMENT) continue;
            names.putIfAbsent(a.getDoctorId(), a.getDoctorName());
            long minutes = a.getEndAt() == null ? 0 : Math.max(0, Duration.between(a.getStartAt(), a.getEndAt()).toMinutes());
            long[] s = sums.computeIfAbsent(a.getDoctorId(), k -> new long[3]);
            s[0] += minutes;
            if (a.getStatus() == AppointmentStatus.COMPLETED) s[1] += minutes;
            if (a.getStatus() == AppointmentStatus.NO_SHOW) s[2]++;
        }
        Map<String, Long> available = new HashMap<>();
        LocalDate first = from.atZone(zone).toLocalDate(), last = to.atZone(zone).toLocalDate();
        for (DoctorSchedule s : schedules) {
            long total = 0;
            for (LocalDate day = first; day.isBefore(last); day = day.plusDays(1)) {
                final LocalDate dd = day;
                if (s.getTimeOff().stream().anyMatch(o -> o.getFrom() != null && o.getTo() != null && !dd.isBefore(o.getFrom()) && !dd.isAfter(o.getTo()))) continue;
                DayOfWeek dow = day.getDayOfWeek();
                for (var b : s.getWeekly()) if (b.getDay() == dow && b.getStart() != null && b.getEnd() != null) total += Math.max(0, b.endMinute() - b.startMinute());
            }
            available.put(s.getDoctorId(), total);
            sums.computeIfAbsent(s.getDoctorId(), k -> new long[3]);
        }
        List<Utilisation> out = new ArrayList<>();
        sums.forEach((id, s) -> {
            long avail = available.getOrDefault(id, 0L);
            out.add(new Utilisation(id, names.get(id), avail, s[0], s[1], avail == 0 ? null : round1(Math.min(100.0, 100.0 * s[0] / avail)), s[2]));
        });
        out.sort(Comparator.comparing((Utilisation u) -> u.percent() == null ? -1 : u.percent()).reversed());
        return out;
    }

    /**
     * Estimated chance of a no-show: the patient's own record, pulled towards the clinic's rate when there is little
     * history, raised for bookings made long ago and for hours with many no-shows.
     */
    static List<Risk> risks(List<Appointment> past, List<Appointment> upcoming, ZoneId zone) {
        long kept = past.stream().filter(IntelligenceService::kept).count(), missed = past.stream().filter(a -> a.getStatus() == AppointmentStatus.NO_SHOW).count();
        double base = kept + missed < 20 ? 0.1 : (double) missed / (kept + missed);
        Map<String, int[]> byPatient = new HashMap<>(); // kept, missed
        int[][] byHour = new int[24][2];
        for (Appointment a : past) {
            boolean k = kept(a), m = a.getStatus() == AppointmentStatus.NO_SHOW;
            if (!k && !m) continue;
            if (a.getPatientId() != null) byPatient.computeIfAbsent(a.getPatientId(), x -> new int[2])[m ? 1 : 0]++;
            byHour[a.getStartAt().atZone(zone).getHour()][m ? 1 : 0]++;
        }
        List<Risk> out = new ArrayList<>();
        for (Appointment a : upcoming) {
            List<Factor> factors = new ArrayList<>();
            int[] h = a.getPatientId() == null ? new int[2] : byPatient.getOrDefault(a.getPatientId(), new int[2]);
            double p = (h[1] + PRIOR_WEIGHT * base) / (h[0] + h[1] + PRIOR_WEIGHT);
            if (h[1] > 0) factors.add(new Factor("PAST_NO_SHOWS", h[1] + "/" + (h[0] + h[1])));
            if (h[0] + h[1] == 0) {
                factors.add(new Factor("FIRST_VISIT", null));
                p *= 1.2;
            }
            if (a.getCreatedAt() != null) {
                long lead = Duration.between(a.getCreatedAt(), a.getStartAt()).toDays();
                if (lead >= 14) {
                    factors.add(new Factor("BOOKED_LONG_AGO", String.valueOf(lead)));
                    p *= lead >= 30 ? 1.5 : 1.25;
                }
            }
            int[] hr = byHour[a.getStartAt().atZone(zone).getHour()];
            if (hr[0] + hr[1] >= 10) {
                double hourRate = (double) hr[1] / (hr[0] + hr[1]);
                if (hourRate > base * 1.3) {
                    factors.add(new Factor("RISKY_HOUR", String.valueOf(Math.round(hourRate * 100))));
                    p *= Math.min(1.5, hourRate / Math.max(base, 0.01));
                }
            }
            int percent = (int) Math.round(Math.min(0.95, p) * 100);
            Level level = percent >= 30 ? Level.HIGH : percent >= 15 ? Level.MEDIUM : Level.LOW;
            out.add(new Risk(a.getId(), a.getStartAt(), a.getPatientId(), a.getPatientName(), a.getDoctorName(), percent, level, factors));
        }
        out.sort(Comparator.comparingInt(Risk::percent).reversed());
        return out.size() > 100 ? out.subList(0, 100) : out;
    }

    /** New patients per month (first completed visit) and how many came back within 30/90/180 days. */
    static List<Cohort> retention(List<Appointment> past, ZoneId zone, Instant now) {
        Map<String, List<Instant>> visits = new HashMap<>();
        for (Appointment a : past) if (a.getStatus() == AppointmentStatus.COMPLETED && a.getPatientId() != null) visits.computeIfAbsent(a.getPatientId(), k -> new ArrayList<>()).add(a.getStartAt());
        Map<YearMonth, List<List<Instant>>> cohorts = new TreeMap<>();
        Instant cutoff = now.minus(365, ChronoUnit.DAYS);
        visits.forEach((p, v) -> {
            v.sort(Comparator.naturalOrder());
            if (v.getFirst().isBefore(cutoff)) return; // only patients whose first visit we can see
            cohorts.computeIfAbsent(YearMonth.from(v.getFirst().atZone(zone)), k -> new ArrayList<>()).add(v);
        });
        List<Cohort> out = new ArrayList<>();
        cohorts.forEach((month, list) -> out.add(new Cohort(month.toString(), list.size(), back(list, 30, now), back(list, 90, now), back(list, 180, now))));
        return out.size() > 12 ? out.subList(out.size() - 12, out.size()) : out;
    }

    private static Double back(List<List<Instant>> cohort, int days, Instant now) {
        List<List<Instant>> old = cohort.stream().filter(v -> v.getFirst().plus(days, ChronoUnit.DAYS).isBefore(now)).toList();
        if (old.isEmpty()) return null;
        long came = old.stream().filter(v -> v.size() > 1 && !v.get(1).isAfter(v.getFirst().plus(days, ChronoUnit.DAYS))).count();
        return round1(100.0 * came / old.size());
    }

    /** Patients with a chronic condition and no completed visit for 6 months: people to call back. */
    private List<Lapsed> lapsed(TenantContext ctx, List<Appointment> past, Instant now, ZoneId zone) {
        Map<String, Instant> last = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Appointment a : past) if (a.getStatus() == AppointmentStatus.COMPLETED && a.getPatientId() != null) {
            last.merge(a.getPatientId(), a.getStartAt(), (x, y) -> x.isAfter(y) ? x : y);
            names.put(a.getPatientId(), a.getPatientName());
        }
        Instant limit = now.minus(180, ChronoUnit.DAYS);
        List<String> candidates = last.entrySet().stream().filter(e -> e.getValue().isBefore(limit)).map(Map.Entry::getKey).toList();
        if (candidates.isEmpty()) return List.of();
        List<HistoryEntry> chronic = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").in(candidates)
                .and("category").is(HistoryCategory.CHRONIC_CONDITION).and("status").is(HistoryEntry.Status.ACTIVE)), HistoryEntry.class);
        Map<String, String> condition = new LinkedHashMap<>();
        for (HistoryEntry h : chronic) condition.putIfAbsent(h.getPatientId(), h.getTitle());
        return condition.entrySet().stream().map(e -> new Lapsed(e.getKey(), names.get(e.getKey()), e.getValue(), last.get(e.getKey()).atZone(zone).toLocalDate()))
                .sorted(Comparator.comparing(Lapsed::lastVisit)).limit(50).toList();
    }

    private ZoneId zone(String clinicId) {
        return clinics.findById(clinicId).map(c -> {
            try { return ZoneId.of(c.getTimezone()); } catch (Exception e) { return ZoneId.of("Africa/Cairo"); }
        }).orElse(ZoneId.of("Africa/Cairo"));
    }

    static Double round1(double v) { return Math.round(v * 10) / 10.0; }
}
