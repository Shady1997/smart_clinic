package com.smartclinic.cashdesk;

import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.service.ClinicSequenceService;
import com.smartclinic.payments.domain.PaymentStatus;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

/** The clinic's cash desk (الخزنة): receipts, expenses, refunds and the end-of-day count. */
@Service
public class CashService {
    public static final Set<String> INCOME_CATEGORIES = Set.of("CONSULTATION", "FOLLOW_UP", "PROCEDURE", "LAB", "IMAGING", "MEDICATION", "PACKAGE", "OTHER");
    public static final Set<String> EXPENSE_CATEGORIES = Set.of("RENT", "SALARIES", "SUPPLIES", "UTILITIES", "MAINTENANCE", "MARKETING", "TAXES", "OTHER");
    static final long MAX_AMOUNT_MINOR = 100_000_000L;

    /** amountMinor: the full price; with redeemPoints the patient pays less and the entry records what was received. */
    public record EntryInput(CashEntry.Type type, long amountMinor, CashEntry.Method method, String category, String description,
                             String appointmentId, String patientId, Integer redeemPoints) {
        public EntryInput(CashEntry.Type type, long amountMinor, CashEntry.Method method, String category, String description,
                          String appointmentId, String patientId) {
            this(type, amountMinor, method, category, description, appointmentId, patientId, null);
        }
    }

    public record MethodTotal(CashEntry.Method method, long incomeMinor, long refundMinor, long expenseMinor, long netMinor) {}

    public record DaySummary(long incomeMinor, long refundMinor, long expenseMinor, long netMinor, long expectedCashMinor,
                             int receipts, List<MethodTotal> byMethod, long onlinePaidMinor, int onlinePayments) {}

    public record DayView(String date, String currency, boolean today, List<CashEntry> entries, DaySummary summary, DayClose closed) {}

    public record Receipt(CashEntry entry, String clinicName, String clinicPhone, String clinicAddress, String timezone) {}

    private final CashEntryRepository entries;
    private final DayCloseRepository closes;
    private final ClinicRepository clinics;
    private final AppointmentRepository appointments;
    private final PatientClinicLinkRepository links;
    private final PlatformUserRepository users;
    private final ClinicSequenceService sequences;
    private final MongoTemplate mongo;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.loyalty.LoyaltyService> loyalty;

    public CashService(CashEntryRepository entries, DayCloseRepository closes, ClinicRepository clinics, AppointmentRepository appointments,
                       PatientClinicLinkRepository links, PlatformUserRepository users, ClinicSequenceService sequences,
                       MongoTemplate mongo, AuditService audit) {
        this.entries = entries;
        this.closes = closes;
        this.clinics = clinics;
        this.appointments = appointments;
        this.links = links;
        this.users = users;
        this.sequences = sequences;
        this.mongo = mongo;
        this.audit = audit;
    }

    public CashEntry record(TenantContext ctx, EntryInput in) {
        Clinic clinic = clinic(ctx);
        if (in.type() == null) throw invalid("Choose the entry type.");
        if (in.amountMinor() <= 0 || in.amountMinor() > MAX_AMOUNT_MINOR) throw invalid("Enter an amount greater than zero.");
        if (in.method() == null) throw invalid("Choose how the money was paid.");
        String category = in.category() == null || in.category().isBlank() ? "OTHER" : in.category().trim();
        Set<String> allowed = in.type() == CashEntry.Type.EXPENSE ? EXPENSE_CATEGORIES : INCOME_CATEGORIES;
        if (!allowed.contains(category)) throw invalid("Choose a category from the list.");
        String description = in.description() == null || in.description().isBlank() ? null : in.description().strip();
        if (description != null && description.length() > 300) throw invalid("Some text is too long. Shorten it and try again.");
        if (in.type() == CashEntry.Type.EXPENSE && description == null && "OTHER".equals(category)) throw invalid("Describe the expense.");

        String today = today(clinic);
        requireOpen(clinic.getId(), today);

        var e = new CashEntry();
        e.setOrganizationId(ctx.organizationId());
        e.setClinicId(clinic.getId());
        e.setType(in.type());
        e.setAmountMinor(in.amountMinor());
        e.setCurrency(clinic.getCurrency());
        e.setMethod(in.method());
        e.setCategory(category);
        e.setDescription(description);
        e.setBusinessDate(today);
        e.setRecordedAt(Instant.now());
        e.setRecordedBy(ctx.userId());
        e.setRecordedByName(users.findById(ctx.userId()).map(u -> u.getDisplayName()).orElse(null));

        if (in.type() != CashEntry.Type.EXPENSE) {
            if (in.appointmentId() != null && !in.appointmentId().isBlank()) {
                var a = appointments.findByIdAndClinicId(in.appointmentId(), clinic.getId())
                        .orElseThrow(() -> new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND, "Appointment not found."));
                if (in.type() == CashEntry.Type.INCOME && !entries.findByClinicIdAndAppointmentIdInAndVoidedFalse(clinic.getId(), List.of(a.getId())).stream()
                        .filter(x -> x.getType() == CashEntry.Type.INCOME).toList().isEmpty()) {
                    throw invalid("This appointment has already been paid at the desk. Void the old receipt first if it was wrong.");
                }
                e.setAppointmentId(a.getId());
                e.setPatientId(a.getPatientId());
                e.setPatientName(a.getPatientName());
                e.setMedicalRecordNumber(a.getMedicalRecordNumber());
                e.setDoctorId(a.getDoctorId());
                e.setDoctorName(a.getDoctorName());
            } else if (in.patientId() != null && !in.patientId().isBlank()) {
                var link = links.findByClinicIdAndPatientIdAndStatus(clinic.getId(), in.patientId(), "ACTIVE")
                        .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
                e.setPatientId(in.patientId());
                e.setPatientName(link.getDemographics() == null ? null : link.getDemographics().getFullName());
                e.setMedicalRecordNumber(link.getMedicalRecordNumber());
            }
            e.setReceiptNumber(sequences.next(clinic.getId(), "cash-receipt"));
        }
        int wanted = in.redeemPoints() == null ? 0 : in.redeemPoints();
        com.smartclinic.loyalty.LoyaltyMath.Quote quote = new com.smartclinic.loyalty.LoyaltyMath.Quote(0, 0);
        var l = loyalty == null ? null : loyalty.getIfAvailable();
        if (wanted > 0) {
            if (in.type() != CashEntry.Type.INCOME || e.getPatientId() == null) throw invalid("Points can only be used on a payment from a patient.");
            if (l == null) throw invalid("This clinic doesn't have a points program.");
            var program = l.program(clinic.getId());
            int balance = l.balance(clinic.getId(), e.getPatientId());
            if (wanted > balance) throw invalid("Not enough points.");
            quote = com.smartclinic.loyalty.LoyaltyMath.quote(program, balance, wanted, in.amountMinor());
            if (quote.points() == 0) throw invalid("Use at least the smallest number of points the clinic allows.");
            e.setAmountMinor(in.amountMinor() - quote.discountMinor());
            e.setPointsRedeemed(quote.points());
            e.setPointsDiscountMinor(quote.discountMinor());
        }
        try {
            e = entries.save(e);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "Two receipts were saved at the same moment. Try again.");
        }
        if (l != null && in.type() == CashEntry.Type.INCOME && e.getPatientId() != null) {
            if (quote.points() > 0) {
                l.redeem(ctx.organizationId(), clinic.getId(), e.getPatientId(), quote.points(), in.amountMinor(), clinic.getCurrency(),
                        e.getAppointmentId(), e.getId(), ctx.userId(), false);
            }
            l.earnForPayment(ctx.organizationId(), clinic.getId(), e.getPatientId(), e.getAmountMinor(), e.getId(), ctx.userId());
        }
        audit.record("CASH_" + in.type().name(), "CashEntry", e.getId(), AuditOutcome.SUCCESS,
                Map.of("amountMinor", e.getAmountMinor(), "method", e.getMethod().name()));
        return e;
    }

    public CashEntry voidEntry(TenantContext ctx, String id, String reason) {
        Clinic clinic = clinic(ctx);
        if (reason == null || reason.isBlank()) throw invalid("Give a reason for voiding.");
        if (reason.length() > 300) throw invalid("Some text is too long. Shorten it and try again.");
        var e = entries.findByIdAndClinicId(id, clinic.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CASH_ENTRY_NOT_FOUND, "Entry not found."));
        if (e.isVoided()) return e;
        requireOpen(clinic.getId(), e.getBusinessDate());
        e.setVoided(true);
        e.setVoidReason(reason.strip());
        e.setVoidedAt(Instant.now());
        e.setVoidedBy(ctx.userId());
        e = entries.save(e);
        var lv = loyalty == null ? null : loyalty.getIfAvailable();
        if (lv != null) lv.reverseForCashEntry(clinic.getId(), e.getId(), ctx.userId());
        audit.record("CASH_ENTRY_VOIDED", "CashEntry", e.getId(), AuditOutcome.SUCCESS, Map.of("reason", e.getVoidReason()));
        return e;
    }

    public DayView day(TenantContext ctx, LocalDate date) {
        Clinic clinic = clinic(ctx);
        String today = today(clinic);
        String d = date == null ? today : date.toString();
        var list = entries.findByClinicIdAndBusinessDateOrderByRecordedAtAsc(clinic.getId(), d);
        return new DayView(d, clinic.getCurrency(), d.equals(today), list, summarize(clinic, d, list),
                closes.findByClinicIdAndBusinessDate(clinic.getId(), d).orElse(null));
    }

    public DayClose close(TenantContext ctx, LocalDate date, long countedCashMinor, String note) {
        Clinic clinic = clinic(ctx);
        String today = today(clinic);
        String d = date == null ? today : date.toString();
        if (d.compareTo(today) > 0) throw invalid("You can't close a day that hasn't started yet.");
        if (countedCashMinor < 0 || countedCashMinor > MAX_AMOUNT_MINOR * 10) throw invalid("Enter the cash you counted.");
        if (note != null && note.length() > 500) throw invalid("Some text is too long. Shorten it and try again.");
        requireOpen(clinic.getId(), d);
        var s = summarize(clinic, d, entries.findByClinicIdAndBusinessDateOrderByRecordedAtAsc(clinic.getId(), d));
        var c = new DayClose();
        c.setOrganizationId(ctx.organizationId());
        c.setClinicId(clinic.getId());
        c.setBusinessDate(d);
        c.setExpectedCashMinor(s.expectedCashMinor());
        c.setCountedCashMinor(countedCashMinor);
        c.setDifferenceMinor(countedCashMinor - s.expectedCashMinor());
        c.setIncomeMinor(s.incomeMinor());
        c.setExpenseMinor(s.expenseMinor());
        c.setRefundMinor(s.refundMinor());
        c.setNote(note == null || note.isBlank() ? null : note.strip());
        c.setClosedAt(Instant.now());
        c.setClosedBy(ctx.userId());
        c.setClosedByName(users.findById(ctx.userId()).map(u -> u.getDisplayName()).orElse(null));
        try {
            c = closes.save(c);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CASH_DAY_CLOSED, "This day is already closed.");
        }
        audit.record("CASH_DAY_CLOSED", "DayClose", c.getId(), AuditOutcome.SUCCESS,
                Map.of("date", d, "differenceMinor", c.getDifferenceMinor()));
        return c;
    }

    public Receipt receipt(TenantContext ctx, String id) {
        Clinic clinic = clinic(ctx);
        var e = entries.findByIdAndClinicId(id, clinic.getId())
                .filter(x -> x.getReceiptNumber() != null)
                .orElseThrow(() -> new BusinessException(ErrorCode.CASH_ENTRY_NOT_FOUND, "Entry not found."));
        var a = clinic.getAddress();
        String address = a == null ? null : String.join(", ", java.util.stream.Stream.of(a.getStreet(), a.getArea(), a.getCity())
                .filter(x -> x != null && !x.isBlank()).toList());
        return new Receipt(e, clinic.getName(), clinic.getContact() == null ? null : clinic.getContact().getPhone(), address, clinic.getTimezone());
    }

    /** appointmentId → receipt number, for appointments already paid at the desk. */
    public Map<String, Long> paidAppointments(TenantContext ctx, Collection<String> appointmentIds) {
        if (appointmentIds == null || appointmentIds.isEmpty()) return Map.of();
        if (appointmentIds.size() > 500) throw invalid("Too many appointments in one request.");
        Map<String, Long> out = new HashMap<>();
        entries.findByClinicIdAndAppointmentIdInAndVoidedFalse(ctx.clinicId(), appointmentIds).stream()
                .filter(e -> e.getType() == CashEntry.Type.INCOME)
                .forEach(e -> out.put(e.getAppointmentId(), e.getReceiptNumber()));
        return out;
    }

    // ---------------------------------------------------------------------------------------------

    DaySummary summarize(Clinic clinic, String date, List<CashEntry> list) {
        long income = 0, refund = 0, expense = 0;
        int receipts = 0;
        Map<CashEntry.Method, long[]> byMethod = new EnumMap<>(CashEntry.Method.class);
        for (var e : list) {
            if (e.isVoided()) continue;
            long[] m = byMethod.computeIfAbsent(e.getMethod(), k -> new long[3]);
            switch (e.getType()) {
                case INCOME -> { income += e.getAmountMinor(); m[0] += e.getAmountMinor(); receipts++; }
                case REFUND -> { refund += e.getAmountMinor(); m[1] += e.getAmountMinor(); }
                case EXPENSE -> { expense += e.getAmountMinor(); m[2] += e.getAmountMinor(); }
            }
        }
        List<MethodTotal> methods = new ArrayList<>();
        byMethod.forEach((k, v) -> methods.add(new MethodTotal(k, v[0], v[1], v[2], v[0] - v[1] - v[2])));
        long[] cash = byMethod.getOrDefault(CashEntry.Method.CASH, new long[3]);
        // Online payments the patient made for this clinic on that day (shown for completeness; not in the drawer).
        ZoneId zone = zone(clinic);
        LocalDate d = LocalDate.parse(date);
        var q = new Query(Criteria.where("clinicId").is(clinic.getId())
                .and("status").in(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED)
                .and("paidAt").gte(d.atStartOfDay(zone).toInstant()).lt(d.plusDays(1).atStartOfDay(zone).toInstant()));
        long online = 0;
        int onlineCount = 0;
        for (var p : mongo.find(q, PaymentTransaction.class)) {
            online += p.getAmountMinor() - p.getRefundedMinor();
            onlineCount++;
        }
        return new DaySummary(income, refund, expense, income - refund - expense, cash[0] - cash[1] - cash[2], receipts, methods,
                online, onlineCount);
    }

    private void requireOpen(String clinicId, String date) {
        if (closes.findByClinicIdAndBusinessDate(clinicId, date).isPresent()) {
            throw new BusinessException(ErrorCode.CASH_DAY_CLOSED, "This day is closed. Entries can't be added or voided after closing.");
        }
    }

    private Clinic clinic(TenantContext ctx) {
        if (ctx.clinicId() == null) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Choose a clinic first.");
        return clinics.findByIdAndOrganizationId(ctx.clinicId(), ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
    }

    static ZoneId zone(Clinic c) {
        try {
            return c.getTimezone() == null ? ZoneId.of("Africa/Cairo") : ZoneId.of(c.getTimezone());
        } catch (DateTimeException e) {
            return ZoneId.of("Africa/Cairo");
        }
    }

    private static String today(Clinic c) { return LocalDate.now(zone(c)).toString(); }

    private static BusinessException invalid(String message) { return new BusinessException(ErrorCode.VALIDATION_FAILED, message); }
}
