package com.smartclinic.appointments.service;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.domain.Patient;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Patient-portal booking. Authority comes from the patient's own profile plus an ACTIVE link to the
 * clinic (created by clinic registration or the patient's share code) — not from any tenant header.
 */
@Service
public class PatientBookingService {
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.family.FamilyService> family;
    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final ScheduleService schedules;
    private final AppointmentService appointments;
    private final AppointmentRepository repo;
    private final com.smartclinic.payments.service.PaymentService paymentService;
    private final com.smartclinic.identity.repo.PlatformUserRepository users;

    public record BookingResult(Appointment appointment, String paymentId, String checkoutUrl) {}

    public PatientBookingService(PatientRepository patients, PatientClinicLinkRepository links, ClinicRepository clinics,
                                 ScheduleService schedules, AppointmentService appointments, AppointmentRepository repo,
                                 com.smartclinic.payments.service.PaymentService paymentService,
                                 com.smartclinic.identity.repo.PlatformUserRepository users) {
        this.paymentService = paymentService;
        this.users = users;
        this.patients = patients;
        this.links = links;
        this.clinics = clinics;
        this.schedules = schedules;
        this.appointments = appointments;
        this.repo = repo;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<com.smartclinic.loyalty.LoyaltyService> loyalty;

    public List<ScheduleService.DoctorView> doctors(String userId, String clinicId) {
        requireConnection(userId, clinicId);
        return schedules.doctors(clinicId).stream().filter(ScheduleService.DoctorView::allowPatientBooking).toList();
    }

    public List<ScheduleService.Slot> availability(String userId, String clinicId, String doctorId, LocalDate from, LocalDate to) {
        requireConnection(userId, clinicId);
        return schedules.availability(clinicId, doctorId, from, to, true);
    }

    /**
     * Books from the portal. If the doctor requires prepayment, the slot is held (PENDING_PAYMENT) and a
     * checkout is created; the appointment is confirmed only when the provider confirms the payment.
     */
    public BookingResult book(String userId, String clinicId, String doctorId, Instant startAt, String reason, String idempotencyKey) {
        return book(userId, clinicId, doctorId, startAt, reason, idempotencyKey, 0);
    }

    /** redeemPoints: points the patient chose to use as a discount (0 = none). */
    public BookingResult book(String userId, String clinicId, String doctorId, Instant startAt, String reason, String idempotencyKey,
                              int redeemPoints) {
        return book(userId, clinicId, doctorId, startAt, reason, idempotencyKey, redeemPoints, null);
    }

    /** forPatientId: book for a family member the clinic linked to this account (guardian); null = for myself. */
    public BookingResult book(String userId, String clinicId, String doctorId, Instant startAt, String reason, String idempotencyKey,
                              int redeemPoints, String forPatientId) {
        Patient p = forPatientId == null || forPatientId.isBlank() ? requireConnection(userId, clinicId)
                : family.getObject().requireDependent(userId, clinicId, forPatientId);
        var clinic = clinics.findById(clinicId).orElseThrow();
        var schedule = schedules.find(clinicId, doctorId).orElse(null);
        boolean prepay = schedule != null && schedule.isRequirePrepayment() && schedule.getConsultationFeeMinor() > 0;
        Appointment a = appointments.book(userId, clinic.getOrganizationId(), clinicId, p.getId(), doctorId, startAt, reason,
                Appointment.Source.PATIENT_PORTAL, prepay);
        long fee = schedule == null ? 0 : schedule.getConsultationFeeMinor();
        long price = OnlinePricing.price(fee, schedule == null ? 0 : schedule.getOnlineDiscountPercent());
        if (fee > 0) {   // keep what the patient was promised, even if the doctor changes the fee later
            a.setFeeMinor(fee);
            a.setOnlineDiscountPercent(schedule.getOnlineDiscountPercent());
            a.setPriceMinor(price);
            a.setCurrency(clinic.getCurrency());
            if (redeemPoints > 0) {
                var l = loyalty == null ? null : loyalty.getIfAvailable();
                if (l != null) {
                    try {
                        var r = l.redeem(clinic.getOrganizationId(), clinicId, p.getId(), redeemPoints, price, clinic.getCurrency(),
                                a.getId(), null, userId, true);
                        price -= r.discountMinor();
                        a.setPriceMinor(price);
                        a.setPointsRedeemed(r.points());
                        a.setPointsDiscountMinor(r.discountMinor());
                    } catch (RuntimeException e) {
                        appointments.cancel(userId, a, "POINTS_NOT_USABLE"); // don't keep a slot the patient didn't agree to
                        throw e;
                    }
                }
            }
            a = repo.save(a);
        }
        if (!prepay) return new BookingResult(a, null, null);

        var user = users.findById(userId).orElseThrow();
        try {
            var payment = paymentService.create(new com.smartclinic.payments.service.PaymentService.CreateRequest(
                    clinic.getOrganizationId(), clinicId, clinic.getName(), clinic.getCountryCode(), userId, p.getId(),
                    a.getPatientName(), user.getEmail(), user.getPhone(),
                    com.smartclinic.payments.domain.PaymentPurpose.APPOINTMENT_PREPAYMENT, a.getId(),
                    "Consultation — " + java.util.Objects.toString(a.getDoctorName(), "") + " — " + clinic.getName(),
                    price, clinic.getCurrency(), currencyDigits(clinic.getCurrency()), idempotencyKey));
            return new BookingResult(a, payment.getId(), payment.getCheckoutUrl());
        } catch (RuntimeException e) {
            appointments.cancel(userId, a, "PAYMENT_NOT_COMPLETED"); // release the hold if checkout couldn't start
            throw e;
        }
    }

    /** Resume payment for a held appointment (e.g. the patient closed the checkout tab). */
    public BookingResult resumePayment(String userId, String appointmentId) {
        Patient p = patients.findByPlatformUserId(userId).orElseThrow(PatientBookingService::notFound);
        Appointment a = repo.findById(appointmentId).filter(x -> x.getPatientId().equals(p.getId())).orElseThrow(PatientBookingService::notFound);
        var payment = paymentService.latestFor(com.smartclinic.payments.domain.PaymentPurpose.APPOINTMENT_PREPAYMENT, a.getId())
                .filter(x -> a.getStatus() == AppointmentStatus.PENDING_PAYMENT
                        && x.getStatus() == com.smartclinic.payments.domain.PaymentStatus.PENDING
                        && x.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_STATE, "This payment has expired. Please book again."));
        return new BookingResult(a, payment.getId(), payment.getCheckoutUrl());
    }

    static int currencyDigits(String currency) {
        try {
            return java.util.Currency.getInstance(currency).getDefaultFractionDigits();
        } catch (IllegalArgumentException e) {
            return 2;
        }
    }

    public List<Appointment> mine(String userId) {
        var patient = patients.findByPlatformUserId(userId);
        if (patient.isEmpty()) return List.of();
        return repo.findByPatientIdOrderByStartAtDesc(patient.get().getId());
    }

    public Appointment cancel(String userId, String appointmentId) {
        Patient p = patients.findByPlatformUserId(userId).orElseThrow(PatientBookingService::notFound);
        Appointment a = repo.findById(appointmentId)
                .filter(x -> x.getPatientId().equals(p.getId()) || family.getObject().isGuardian(userId, x.getClinicId(), x.getPatientId()))
                .orElseThrow(PatientBookingService::notFound);
        if ((a.getStatus() != AppointmentStatus.BOOKED && a.getStatus() != AppointmentStatus.PENDING_PAYMENT)
                || a.getStartAt().isBefore(Instant.now())) {
            throw new BusinessException(ErrorCode.APPOINTMENT_STATE, "Only upcoming booked appointments can be cancelled online.");
        }
        return appointments.cancel(userId, a, "Cancelled by patient");
    }

    private Patient requireConnection(String userId, String clinicId) {
        Patient p = patients.findByPlatformUserId(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Create your profile first."));
        links.findByClinicIdAndPatientIdAndStatus(clinicId, p.getId(), "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "You are not connected to this clinic."));
        return p;
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND, "Appointment not found.");
    }
}
