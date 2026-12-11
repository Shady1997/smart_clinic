package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.DoctorSchedule;
import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.appointments.repo.DoctorScheduleRepository;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** Doctor schedules and slot availability (SC-108 – SC-110). All wall-clock times use the clinic's zone. */
@Service
public class ScheduleService {
    public record DoctorView(String userId, String displayName, boolean hasSchedule, boolean allowPatientBooking, int slotMinutes,
                             long consultationFeeMinor, String currency, boolean requirePrepayment,
                             int onlineDiscountPercent, long onlinePriceMinor, String position) {}
    public record Slot(Instant start, Instant end) {}

    static final int MAX_RANGE_DAYS = 31;

    private final DoctorScheduleRepository schedules;
    private final AppointmentRepository appointments;
    private final ClinicMembershipRepository members;
    private final ClinicRepository clinics;
    private final PlatformUserRepository users;
    private final AuditService audit;

    public ScheduleService(DoctorScheduleRepository schedules, AppointmentRepository appointments, ClinicMembershipRepository members,
                           ClinicRepository clinics, PlatformUserRepository users, AuditService audit) {
        this.schedules = schedules;
        this.appointments = appointments;
        this.members = members;
        this.clinics = clinics;
        this.users = users;
        this.audit = audit;
    }

    public List<DoctorView> doctors(String clinicId) {
        var doctorMembers = members.findByClinicIdAndStatusNot(clinicId, MembershipStatus.REMOVED).stream()
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE && m.getRoles().contains(SystemRole.DOCTOR.name()))
                .toList();
        Map<String, DoctorSchedule> byDoctor = schedules.findByClinicId(clinicId).stream()
                .collect(Collectors.toMap(DoctorSchedule::getDoctorId, s -> s));
        Map<String, String> names = new HashMap<>();
        users.findAllById(doctorMembers.stream().map(ClinicMembership::getUserId).toList())
                .forEach(u -> names.put(u.getId(), u.getDisplayName()));
        String currency = clinics.findById(clinicId).map(Clinic::getCurrency).orElse(null);
        return doctorMembers.stream().map(m -> {
            var s = byDoctor.get(m.getUserId());
            boolean has = s != null && !s.getWeekly().isEmpty();
            return new DoctorView(m.getUserId(), names.get(m.getUserId()), has, has && s.isAllowPatientBooking(),
                    s == null ? 0 : s.getSlotMinutes(), s == null ? 0 : s.getConsultationFeeMinor(), currency,
                    s != null && s.isRequirePrepayment() && s.getConsultationFeeMinor() > 0,
                    s == null || s.getConsultationFeeMinor() <= 0 ? 0 : s.getOnlineDiscountPercent(),
                    s == null ? 0 : OnlinePricing.price(s.getConsultationFeeMinor(), s.getOnlineDiscountPercent()), m.getPosition());
        }).sorted(Comparator.comparing(d -> Objects.toString(d.displayName(), ""))).toList();
    }

    public DoctorSchedule get(TenantContext ctx, String doctorId) {
        requireDoctor(ctx.clinicId(), doctorId);
        return schedules.findByClinicIdAndDoctorId(ctx.clinicId(), doctorId).orElseGet(() -> {
            var s = new DoctorSchedule();
            s.setClinicId(ctx.clinicId());
            s.setDoctorId(doctorId);
            return s;
        });
    }

    /** A doctor edits their own hours; clinic managers can edit anyone's. */
    public DoctorSchedule save(TenantContext ctx, String doctorId, DoctorSchedule in) {
        requireDoctor(ctx.clinicId(), doctorId);
        boolean own = doctorId.equals(ctx.userId()) && ctx.has(Permission.APPOINTMENT_UPDATE);
        if (!own && !ctx.has(Permission.CLINIC_SETTINGS_UPDATE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only the doctor or a clinic manager can change this schedule.");
        }
        validate(in);
        var s = schedules.findByClinicIdAndDoctorId(ctx.clinicId(), doctorId).orElseGet(DoctorSchedule::new);
        s.setOrganizationId(ctx.organizationId());
        s.setClinicId(ctx.clinicId());
        s.setDoctorId(doctorId);
        s.setSlotMinutes(in.getSlotMinutes());
        s.setWeekly(in.getWeekly());
        s.setTimeOff(in.getTimeOff() == null ? new ArrayList<>() : in.getTimeOff());
        s.setAllowPatientBooking(in.isAllowPatientBooking());
        s.setBookingWindowDays(in.getBookingWindowDays());
        s.setMinNoticeMinutes(in.getMinNoticeMinutes());
        s.setConsultationFeeMinor(in.getConsultationFeeMinor());
        s.setRequirePrepayment(in.isRequirePrepayment());
        s.setRefundCutoffHours(in.getRefundCutoffHours());
        s.setOnlineDiscountPercent(in.getOnlineDiscountPercent());
        s = schedules.save(s);
        audit.record("SCHEDULE_UPDATED", "DoctorSchedule", s.getId(), AuditOutcome.SUCCESS, Map.of("doctorId", doctorId));
        return s;
    }

    /**
     * Free slots for a doctor at a clinic between two dates (inclusive), in the clinic's zone.
     * forPatient applies the doctor's minimum notice and booking window.
     */
    public List<Slot> availability(String clinicId, String doctorId, LocalDate from, LocalDate to, boolean forPatient) {
        requireDoctor(clinicId, doctorId);
        if (to.isBefore(from) || from.plusDays(MAX_RANGE_DAYS).isBefore(to)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose a range of up to " + MAX_RANGE_DAYS + " days.");
        }
        var schedule = schedules.findByClinicIdAndDoctorId(clinicId, doctorId).orElse(null);
        if (schedule == null || schedule.getWeekly().isEmpty()) return List.of();
        if (forPatient && !schedule.isAllowPatientBooking()) return List.of();
        ZoneId zone = zone(clinicId);
        Instant earliest = Instant.now().plus(Duration.ofMinutes(forPatient ? schedule.getMinNoticeMinutes() : 0));
        LocalDate lastAllowed = forPatient ? LocalDate.now(zone).plusDays(schedule.getBookingWindowDays()) : null;

        var candidates = SlotGenerator.candidates(schedule, from, to, zone, earliest, lastAllowed);
        if (candidates.isEmpty()) return List.of();
        Instant rangeStart = candidates.get(0).start();
        Instant rangeEnd = candidates.stream().map(SlotGenerator.Window::end).max(Comparator.naturalOrder()).orElse(rangeStart);
        // Busy intervals across ALL clinics this doctor works in.
        var busy = appointments.findByDoctorIdAndStartAtBetweenAndSlotKeyIsNotNull(doctorId, rangeStart.minus(Duration.ofHours(4)), rangeEnd)
                .stream().map(a -> new SlotGenerator.Busy(a.getStartAt(), a.getEndAt())).toList();
        return SlotGenerator.free(candidates, busy).stream().map(w -> new Slot(w.start(), w.end())).toList();
    }

    /** True if start is exactly one of the doctor's free slots. Used to validate bookings. */
    Optional<Slot> findSlot(String clinicId, String doctorId, Instant start, boolean forPatient) {
        LocalDate day = start.atZone(zone(clinicId)).toLocalDate();
        return availability(clinicId, doctorId, day, day, forPatient).stream().filter(s -> s.start().equals(start)).findFirst();
    }

    /** True if start is on the doctor's slot grid for that day (working hours, notice, window), booked or not. */
    boolean isOnGrid(String clinicId, String doctorId, Instant start, boolean forPatient) {
        var schedule = schedules.findByClinicIdAndDoctorId(clinicId, doctorId).orElse(null);
        if (schedule == null || (forPatient && !schedule.isAllowPatientBooking())) return false;
        ZoneId zone = zone(clinicId);
        LocalDate day = start.atZone(zone).toLocalDate();
        Instant earliest = Instant.now().plus(Duration.ofMinutes(forPatient ? schedule.getMinNoticeMinutes() : 0));
        LocalDate lastAllowed = forPatient ? LocalDate.now(zone).plusDays(schedule.getBookingWindowDays()) : null;
        return SlotGenerator.candidates(schedule, day, day, zone, earliest, lastAllowed).stream().anyMatch(w -> w.start().equals(start));
    }

    public Optional<DoctorSchedule> find(String clinicId, String doctorId) {
        return schedules.findByClinicIdAndDoctorId(clinicId, doctorId);
    }

    ZoneId zone(String clinicId) {
        return clinics.findById(clinicId).map(Clinic::getTimezone).map(ZoneId::of).orElse(ZoneId.of("UTC"));
    }

    void requireDoctor(String clinicId, String doctorId) {
        members.findByClinicIdAndUserIdAndStatus(clinicId, doctorId, MembershipStatus.ACTIVE)
                .filter(m -> m.getRoles().contains(SystemRole.DOCTOR.name()))
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCTOR_NOT_IN_CLINIC, "This doctor doesn't work at this clinic."));
    }

    private static void validate(DoctorSchedule s) {
        if (s.getSlotMinutes() < 5 || s.getSlotMinutes() > 240) bad("Slot length must be between 5 and 240 minutes.");
        if (s.getBookingWindowDays() < 1 || s.getBookingWindowDays() > 365) bad("Booking window must be 1–365 days.");
        if (s.getMinNoticeMinutes() < 0 || s.getMinNoticeMinutes() > 10080) bad("Minimum notice must be 0–10080 minutes.");
        if (s.getConsultationFeeMinor() < 0 || s.getConsultationFeeMinor() > 100_000_000L) bad("Enter a valid consultation fee.");
        if (s.isRequirePrepayment() && s.getConsultationFeeMinor() <= 0) bad("Set a consultation fee to require online payment.");
        if (s.getRefundCutoffHours() < 0 || s.getRefundCutoffHours() > 720) bad("Refund cut-off must be 0–720 hours.");
        if (s.getOnlineDiscountPercent() < 0 || s.getOnlineDiscountPercent() > OnlinePricing.MAX_DISCOUNT_PERCENT) {
            bad("The online booking discount must be between 0 and 50%.");
        }
        if (s.getWeekly() == null) s.setWeekly(new ArrayList<>());
        if (s.getWeekly().size() > 42) bad("Too many working blocks.");
        for (var b : s.getWeekly()) {
            if (b.getDay() == null || b.getStart() == null || b.getEnd() == null) bad("Every block needs a day, start and end.");
            if (b.endMinute() <= b.startMinute()) bad("A block must end after it starts.");
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            var blocks = s.getWeekly().stream().filter(b -> b.getDay() == day)
                    .sorted(Comparator.comparing(DoctorSchedule.WeeklyBlock::getStart)).toList();
            for (int i = 1; i < blocks.size(); i++) {
                if (blocks.get(i).startMinute() < blocks.get(i - 1).endMinute()) bad("Working blocks on " + day + " overlap.");
            }
        }
        if (s.getTimeOff() != null) {
            for (var o : s.getTimeOff()) {
                if (o.getFrom() == null || o.getTo() == null || o.getTo().isBefore(o.getFrom())) bad("Time off needs a valid date range.");
            }
        }
    }

    private static void bad(String m) { throw new BusinessException(ErrorCode.SCHEDULE_INVALID, m); }
}
