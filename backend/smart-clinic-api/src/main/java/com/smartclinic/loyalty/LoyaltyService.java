package com.smartclinic.loyalty;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Patients' points: earned on visits and payments, used as a discount at the desk or when booking online. */
@Service
public class LoyaltyService {
    public record ProgramInput(boolean enabled, int pointsPerVisit, long amountPerPointMinor, long pointValueMinor,
                               int minRedeemPoints, int maxDiscountPercent, int expiryMonths, boolean onlineRedemption) {}
    public record Summary(String clinicId, String clinicName, String currency, LoyaltyProgram program, int points, long valueMinor,
                          int expiringPoints, Instant nextExpiry, List<LoyaltyTransaction> history) {}
    public record Redemption(int points, long discountMinor) {}

    private final LoyaltyProgramRepository programs;
    private final LoyaltyTransactionRepository txs;
    private final ClinicRepository clinics;
    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final AuditService audit;

    public LoyaltyService(LoyaltyProgramRepository programs, LoyaltyTransactionRepository txs, ClinicRepository clinics,
                          PatientRepository patients, PatientClinicLinkRepository links, AuditService audit) {
        this.programs = programs;
        this.txs = txs;
        this.clinics = clinics;
        this.patients = patients;
        this.links = links;
        this.audit = audit;
    }

    // ── Program (set by the doctor) ──────────────────────────────────────────────────────────────

    public LoyaltyProgram program(String clinicId) {
        return programs.findByClinicId(clinicId).orElseGet(() -> {
            var p = new LoyaltyProgram();
            p.setClinicId(clinicId);
            return p;
        });
    }

    public LoyaltyProgram saveProgram(TenantContext ctx, ProgramInput in) {
        if (ctx.clinicId() == null) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Choose a clinic first.");
        if (in.pointsPerVisit() < 0 || in.pointsPerVisit() > 10_000) throw invalid("Points per visit must be between 0 and 10,000.");
        if (in.amountPerPointMinor() < 0) throw invalid("The amount per point can't be negative.");
        if (in.pointValueMinor() <= 0 || in.pointValueMinor() > 1_000_000) throw invalid("Enter what one point is worth.");
        if (in.minRedeemPoints() < 1 || in.minRedeemPoints() > 1_000_000) throw invalid("The smallest number of points to use must be at least 1.");
        if (in.maxDiscountPercent() < 1 || in.maxDiscountPercent() > 90) throw invalid("The largest discount must be between 1 and 90%.");
        if (in.expiryMonths() < 0 || in.expiryMonths() > 120) throw invalid("Points can expire after 0 to 120 months (0 = never).");
        if (in.enabled() && in.pointsPerVisit() == 0 && in.amountPerPointMinor() == 0) {
            throw invalid("Choose how patients earn points: per visit, per amount paid, or both.");
        }
        var p = program(ctx.clinicId());
        p.setOrganizationId(ctx.organizationId());
        p.setEnabled(in.enabled());
        p.setPointsPerVisit(in.pointsPerVisit());
        p.setAmountPerPointMinor(in.amountPerPointMinor());
        p.setPointValueMinor(in.pointValueMinor());
        p.setMinRedeemPoints(in.minRedeemPoints());
        p.setMaxDiscountPercent(in.maxDiscountPercent());
        p.setExpiryMonths(in.expiryMonths());
        p.setOnlineRedemption(in.onlineRedemption());
        p = programs.save(p);
        audit.record("LOYALTY_PROGRAM_SAVED", "LoyaltyProgram", p.getId(), AuditOutcome.SUCCESS, Map.of("enabled", in.enabled()));
        return p;
    }

    // ── Balance and history ──────────────────────────────────────────────────────────────────────

    public Summary summary(String clinicId, String patientId) {
        var clinic = clinics.findById(clinicId).orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
        var p = program(clinicId);
        var history = txs.findByClinicIdAndPatientIdOrderByCreatedAtAsc(clinicId, patientId);
        Instant now = Instant.now();
        var b = LoyaltyMath.balance(history, now, now.plus(Duration.ofDays(30)));
        List<LoyaltyTransaction> recent = new ArrayList<>(history);
        java.util.Collections.reverse(recent);
        if (recent.size() > 100) recent = recent.subList(0, 100);
        return new Summary(clinicId, clinic.getName(), clinic.getCurrency(), p, b.points(), (long) b.points() * p.getPointValueMinor(),
                b.expiringPoints(), b.nextExpiry(), recent);
    }

    public int balance(String clinicId, String patientId) {
        return LoyaltyMath.balance(txs.findByClinicIdAndPatientIdOrderByCreatedAtAsc(clinicId, patientId), Instant.now(), null).points();
    }

    /** The patient's points at each clinic they are connected to (patient portal). */
    public List<Summary> mine(String userId) {
        var patient = patients.findByPlatformUserId(userId).orElse(null);
        if (patient == null) return List.of();
        List<Summary> out = new ArrayList<>();
        for (var link : links.findByPatientIdAndStatus(patient.getId(), "ACTIVE")) {
            var p = programs.findByClinicId(link.getClinicId()).orElse(null);
            boolean hasHistory = !txs.findByClinicIdAndPatientIdOrderByCreatedAtAsc(link.getClinicId(), patient.getId()).isEmpty();
            if ((p != null && p.isEnabled()) || hasHistory) out.add(summary(link.getClinicId(), patient.getId()));
        }
        return out;
    }

    public String patientIdOf(String userId) {
        return patients.findByPlatformUserId(userId).map(x -> x.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Create your profile first."));
    }

    // ── Earning ──────────────────────────────────────────────────────────────────────────────────

    /** Once per appointment, when the visit happens. */
    public void earnForVisit(Appointment a, String actorId) {
        var p = programs.findByClinicId(a.getClinicId()).orElse(null);
        if (p == null || !p.isEnabled() || p.getPointsPerVisit() <= 0 || a.getPatientId() == null) return;
        boolean already = txs.findByClinicIdAndAppointmentId(a.getClinicId(), a.getId()).stream()
                .anyMatch(t -> t.getType() == LoyaltyTransaction.Type.EARN_VISIT);
        if (already) return;
        var t = base(a.getOrganizationId(), a.getClinicId(), a.getPatientId(), LoyaltyTransaction.Type.EARN_VISIT, p.getPointsPerVisit(), actorId);
        t.setAppointmentId(a.getId());
        t.setExpiresAt(expiry(p, t.getCreatedAt()));
        txs.save(t);
    }

    /** For money received at the desk (after any points discount). */
    public void earnForPayment(String organizationId, String clinicId, String patientId, long paidMinor, String cashEntryId, String actorId) {
        if (patientId == null) return;
        var p = programs.findByClinicId(clinicId).orElse(null);
        int points = LoyaltyMath.forPayment(p, paidMinor);
        if (points <= 0) return;
        var t = base(organizationId, clinicId, patientId, LoyaltyTransaction.Type.EARN_PAYMENT, points, actorId);
        t.setCashEntryId(cashEntryId);
        t.setExpiresAt(expiry(p, t.getCreatedAt()));
        txs.save(t);
    }

    // ── Using points ─────────────────────────────────────────────────────────────────────────────

    /** Uses up to {@code wanted} points on a price; returns what was actually used (maybe nothing). */
    public Redemption redeem(String organizationId, String clinicId, String patientId, int wanted, long priceMinor, String currency,
                             String appointmentId, String cashEntryId, String actorId, boolean online) {
        if (wanted <= 0) return new Redemption(0, 0);
        var p = programs.findByClinicId(clinicId).orElse(null);
        if (p == null || !p.isEnabled()) throw invalid("This clinic doesn't have a points program.");
        if (online && !p.isOnlineRedemption()) throw invalid("Points can be used at the clinic only.");
        int balance = balance(clinicId, patientId);
        if (wanted > balance) throw invalid("Not enough points.");
        var q = LoyaltyMath.quote(p, balance, wanted, priceMinor);
        if (q.points() == 0) throw invalid("Use at least the smallest number of points the clinic allows.");
        var t = base(organizationId, clinicId, patientId, LoyaltyTransaction.Type.REDEEM, -q.points(), actorId);
        t.setDiscountMinor(q.discountMinor());
        t.setCurrency(currency);
        t.setAppointmentId(appointmentId);
        t.setCashEntryId(cashEntryId);
        txs.save(t);
        return new Redemption(q.points(), q.discountMinor());
    }

    /** Undo everything recorded for a cash entry (voided receipt). */
    public void reverseForCashEntry(String clinicId, String cashEntryId, String actorId) {
        reverseAll(txs.findByClinicIdAndCashEntryId(clinicId, cashEntryId), actorId, "Receipt voided");
    }

    /** Give back points used for an appointment that was cancelled. */
    public void reverseForCancelledAppointment(Appointment a, String actorId) {
        reverseAll(txs.findByClinicIdAndAppointmentId(a.getClinicId(), a.getId()).stream()
                .filter(t -> t.getType() == LoyaltyTransaction.Type.REDEEM).toList(), actorId, "Appointment cancelled");
    }

    /** Staff correction with a reason, e.g. a gift of points or fixing a mistake. */
    public LoyaltyTransaction adjust(TenantContext ctx, String patientId, int points, String note) {
        if (points == 0 || Math.abs(points) > 100_000) throw invalid("Enter the number of points to add or remove.");
        if (note == null || note.isBlank()) throw invalid("Give a reason.");
        if (note.length() > 300) throw invalid("Some text is too long. Shorten it and try again.");
        links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
        if (points < 0 && -points > balance(ctx.clinicId(), patientId)) throw invalid("Not enough points.");
        var p = program(ctx.clinicId());
        var t = base(ctx.organizationId(), ctx.clinicId(), patientId, LoyaltyTransaction.Type.ADJUST, points, ctx.userId());
        t.setNote(note.strip());
        if (points > 0) t.setExpiresAt(expiry(p, t.getCreatedAt()));
        t = txs.save(t);
        audit.record("LOYALTY_ADJUSTED", "LoyaltyTransaction", t.getId(), AuditOutcome.SUCCESS, Map.of("points", points));
        return t;
    }

    // ---------------------------------------------------------------------------------------------

    private void reverseAll(List<LoyaltyTransaction> list, String actorId, String note) {
        for (var t : list) {
            if (t.getType() == LoyaltyTransaction.Type.REVERSE || !txs.findByReversesId(t.getId()).isEmpty()) continue;
            var r = base(t.getOrganizationId(), t.getClinicId(), t.getPatientId(), LoyaltyTransaction.Type.REVERSE, -t.getPoints(), actorId);
            r.setReversesId(t.getId());
            r.setAppointmentId(t.getAppointmentId());
            r.setNote(note);
            if (r.getPoints() > 0) { // points given back keep a fresh expiry
                var p = programs.findByClinicId(t.getClinicId()).orElse(null);
                r.setExpiresAt(p == null ? null : expiry(p, r.getCreatedAt()));
            }
            txs.save(r);
        }
    }

    private static LoyaltyTransaction base(String orgId, String clinicId, String patientId, LoyaltyTransaction.Type type, int points, String actor) {
        var t = new LoyaltyTransaction();
        t.setOrganizationId(orgId);
        t.setClinicId(clinicId);
        t.setPatientId(patientId);
        t.setType(type);
        t.setPoints(points);
        t.setCreatedAt(Instant.now());
        t.setCreatedBy(actor);
        return t;
    }

    static Instant expiry(LoyaltyProgram p, Instant from) {
        if (p == null || p.getExpiryMonths() <= 0) return null;
        return from.atZone(ZoneOffset.UTC).plusMonths(p.getExpiryMonths()).toInstant();
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }

    public Clinic clinic(String id) { return clinics.findById(id).orElse(null); }
}
