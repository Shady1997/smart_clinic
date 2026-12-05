package com.smartclinic.reports;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.cashdesk.CashEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentStatus;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

/**
 * Income and activity reports for one clinic over a date range (clinic's local dates): money taken at the desk,
 * online payments, refunds, expenses and net, plus appointments, visits and new patients — per day and per doctor.
 */
@Service
public class ReportService {
    static final int MAX_DAYS = 366;

    public record Totals(long deskIncomeMinor, long onlineIncomeMinor, long refundMinor, long expenseMinor, long netMinor,
                         int appointments, int completed, int cancelled, int noShows, int onlineBookings, int visits, int newPatients) {}
    public record DayRow(String date, long deskIncomeMinor, long onlineIncomeMinor, long refundMinor, long expenseMinor, long netMinor,
                         int appointments, int completed, int visits, int newPatients) {}
    public record DoctorRow(String doctorId, String doctorName, long incomeMinor, int appointments, int completed, int visits) {}
    public record MethodRow(String method, long incomeMinor, long refundMinor, long expenseMinor) {}
    public record CategoryRow(String type, String category, long amountMinor, int count) {}
    public record Summary(String from, String to, String currency, Totals totals, List<DayRow> days, List<DoctorRow> doctors,
                          List<MethodRow> methods, List<CategoryRow> categories) {}

    private final MongoTemplate mongo;
    private final ClinicRepository clinics;

    public ReportService(MongoTemplate mongo, ClinicRepository clinics) {
        this.mongo = mongo;
        this.clinics = clinics;
    }

    public Summary summary(TenantContext ctx, LocalDate from, LocalDate to) {
        if (ctx.clinicId() == null) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Choose a clinic first.");
        Clinic clinic = clinics.findByIdAndOrganizationId(ctx.clinicId(), ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
        ZoneId zone = zone(clinic);
        if (to == null) to = LocalDate.now(zone);
        if (from == null) from = to.withDayOfMonth(1);
        if (from.isAfter(to)) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The start date must be on or before the end date.");
        if (from.plusDays(MAX_DAYS).isBefore(to.plusDays(1))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose a period of one year or less.");
        }
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        String clinicId = clinic.getId();

        TreeMap<String, long[]> money = new TreeMap<>();  // date → desk, online, refund, expense
        TreeMap<String, int[]> counts = new TreeMap<>();  // date → appointments, completed, visits, newPatients
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            money.put(d.toString(), new long[4]);
            counts.put(d.toString(), new int[4]);
        }
        Map<String, Object[]> doctors = new LinkedHashMap<>(); // id → name, long income, int[] {appointments, completed, visits}
        Map<String, long[]> methods = new TreeMap<>();
        Map<String, Object[]> categories = new TreeMap<>();

        // Desk entries
        var cashQ = new Query(Criteria.where("clinicId").is(clinicId).and("voided").is(false)
                .and("businessDate").gte(from.toString()).lte(to.toString()));
        for (var e : mongo.find(cashQ, CashEntry.class)) {
            long[] m = money.get(e.getBusinessDate());
            if (m == null) continue;
            long[] meth = methods.computeIfAbsent(e.getMethod().name(), k -> new long[3]);
            switch (e.getType()) {
                case INCOME -> { m[0] += e.getAmountMinor(); meth[0] += e.getAmountMinor(); }
                case REFUND -> { m[2] += e.getAmountMinor(); meth[1] += e.getAmountMinor(); }
                case EXPENSE -> { m[3] += e.getAmountMinor(); meth[2] += e.getAmountMinor(); }
            }
            Object[] cat = categories.computeIfAbsent(e.getType().name() + "|" + e.getCategory(), k -> new Object[]{0L, 0});
            cat[0] = (long) cat[0] + e.getAmountMinor();
            cat[1] = (int) cat[1] + 1;
            if (e.getDoctorId() != null) {
                long signed = e.getType() == CashEntry.Type.INCOME ? e.getAmountMinor() : e.getType() == CashEntry.Type.REFUND ? -e.getAmountMinor() : 0;
                doctor(doctors, e.getDoctorId(), e.getDoctorName())[1] = (long) doctor(doctors, e.getDoctorId(), e.getDoctorName())[1] + signed;
            }
        }

        // Online payments (net of refunds), on the day they were paid
        var payQ = new Query(Criteria.where("clinicId").is(clinicId)
                .and("status").in(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED)
                .and("paidAt").gte(start).lt(end));
        List<PaymentTransaction> payments = mongo.find(payQ, PaymentTransaction.class);
        Map<String, Appointment> paidAppointments = new HashMap<>();
        List<String> apptIds = payments.stream().filter(p -> p.getPurpose() == PaymentPurpose.APPOINTMENT_PREPAYMENT && p.getReferenceId() != null)
                .map(PaymentTransaction::getReferenceId).toList();
        if (!apptIds.isEmpty()) {
            mongo.find(new Query(Criteria.where("_id").in(apptIds).and("clinicId").is(clinicId)), Appointment.class)
                    .forEach(a -> paidAppointments.put(a.getId(), a));
        }
        long onlineTotal = 0;
        for (var p : payments) {
            String d = p.getPaidAt().atZone(zone).toLocalDate().toString();
            long net = p.getAmountMinor() - p.getRefundedMinor();
            long[] m = money.get(d);
            if (m != null) m[1] += net;
            onlineTotal += net;
            long[] meth = methods.computeIfAbsent("ONLINE", k -> new long[3]);
            meth[0] += net;
            var a = paidAppointments.get(p.getReferenceId());
            if (a != null && a.getDoctorId() != null) {
                Object[] doc = doctor(doctors, a.getDoctorId(), a.getDoctorName());
                doc[1] = (long) doc[1] + net;
            }
        }

        // Appointments
        int appts = 0, completed = 0, cancelled = 0, noShows = 0, online = 0;
        var apptQ = new Query(Criteria.where("clinicId").is(clinicId).and("startAt").gte(start).lt(end));
        apptQ.fields().include("startAt", "status", "source", "doctorId", "doctorName");
        for (var a : mongo.find(apptQ, Appointment.class)) {
            if (a.getStatus() == AppointmentStatus.PENDING_PAYMENT) continue;
            String d = a.getStartAt().atZone(zone).toLocalDate().toString();
            int[] c = counts.get(d);
            if (a.getStatus() == AppointmentStatus.CANCELLED) { cancelled++; continue; }
            appts++;
            if (a.getSource() == Appointment.Source.PATIENT_PORTAL) online++;
            if (a.getStatus() == AppointmentStatus.NO_SHOW) noShows++;
            boolean done = a.getStatus() == AppointmentStatus.COMPLETED;
            if (done) completed++;
            if (c != null) { c[0]++; if (done) c[1]++; }
            if (a.getDoctorId() != null) {
                int[] dc = (int[]) doctor(doctors, a.getDoctorId(), a.getDoctorName())[2];
                dc[0]++;
                if (done) dc[1]++;
            }
        }

        // Visits (medical records opened)
        int visits = 0;
        var visitQ = new Query(Criteria.where("clinicId").is(clinicId).and("visitDate").gte(start).lt(end));
        visitQ.fields().include("visitDate", "doctorId", "doctorName");
        for (var v : mongo.find(visitQ, MedicalVisit.class)) {
            visits++;
            int[] c = counts.get(v.getVisitDate().atZone(zone).toLocalDate().toString());
            if (c != null) c[2]++;
            if (v.getDoctorId() != null) ((int[]) doctor(doctors, v.getDoctorId(), v.getDoctorName())[2])[2]++;
        }

        // New patients registered at this clinic
        int newPatients = 0;
        var patQ = new Query(Criteria.where("clinicId").is(clinicId).and("createdAt").gte(start).lt(end));
        patQ.fields().include("createdAt");
        for (var l : mongo.find(patQ, PatientClinicLink.class)) {
            if (l.getCreatedAt() == null) continue;
            newPatients++;
            int[] c = counts.get(l.getCreatedAt().atZone(zone).toLocalDate().toString());
            if (c != null) c[3]++;
        }

        long desk = 0, refunds = 0, expenses = 0;
        List<DayRow> days = new ArrayList<>();
        for (var e : money.entrySet()) {
            long[] m = e.getValue();
            int[] c = counts.get(e.getKey());
            desk += m[0];
            refunds += m[2];
            expenses += m[3];
            days.add(new DayRow(e.getKey(), m[0], m[1], m[2], m[3], m[0] + m[1] - m[2] - m[3], c[0], c[1], c[2], c[3]));
        }
        List<DoctorRow> doctorRows = new ArrayList<>();
        doctors.forEach((id, d) -> {
            int[] c = (int[]) d[2];
            doctorRows.add(new DoctorRow(id, (String) d[0], (long) d[1], c[0], c[1], c[2]));
        });
        doctorRows.sort(Comparator.comparingLong(DoctorRow::incomeMinor).reversed().thenComparing(r -> Objects.toString(r.doctorName(), "")));
        List<MethodRow> methodRows = new ArrayList<>();
        methods.forEach((k, v) -> methodRows.add(new MethodRow(k, v[0], v[1], v[2])));
        List<CategoryRow> categoryRows = new ArrayList<>();
        categories.forEach((k, v) -> {
            String[] parts = k.split("\\|", 2);
            categoryRows.add(new CategoryRow(parts[0], parts[1], (long) v[0], (int) v[1]));
        });
        var totals = new Totals(desk, onlineTotal, refunds, expenses, desk + onlineTotal - refunds - expenses,
                appts, completed, cancelled, noShows, online, visits, newPatients);
        return new Summary(from.toString(), to.toString(), clinic.getCurrency(), totals, days, doctorRows, methodRows, categoryRows);
    }

    private static Object[] doctor(Map<String, Object[]> doctors, String id, String name) {
        Object[] d = doctors.computeIfAbsent(id, k -> new Object[]{name, 0L, new int[3]});
        if (d[0] == null && name != null) d[0] = name;
        return d;
    }

    private static ZoneId zone(Clinic c) {
        try {
            return c.getTimezone() == null ? ZoneId.of("Africa/Cairo") : ZoneId.of(c.getTimezone());
        } catch (DateTimeException e) {
            return ZoneId.of("Africa/Cairo");
        }
    }
}
