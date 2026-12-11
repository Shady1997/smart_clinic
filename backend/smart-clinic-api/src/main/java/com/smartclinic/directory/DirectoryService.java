package com.smartclinic.directory;

import com.smartclinic.appointments.service.PatientBookingService;
import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.patients.service.PatientService;
import com.smartclinic.profiles.ClinicProfile;
import com.smartclinic.profiles.ProfileImageService;
import com.smartclinic.profiles.ProfileService;
import com.smartclinic.profiles.PublicViews;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.domain.Organization;
import com.smartclinic.tenancy.domain.OrganizationStatus;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Clinic directory for patients: every listed clinic of an active organization, searchable by city, area,
 * specialty and name, with its bookable doctors, prices and online-booking discount. Booking from here connects
 * the patient's profile to the clinic (with the patient's consent) and then books like the portal does.
 * Shows business details only — never other patients or any clinical data.
 */
@Service
public class DirectoryService {
    public record ClinicCard(String id, String name, String organizationName, String city, String area, String street,
                             String phone, String specialtyCode, String currency, String timezone, int bookableDoctors,
                             long lowestFeeMinor, long lowestOnlinePriceMinor, int bestOnlineDiscountPercent, boolean connected,
                             List<String> extraSpecialtyCodes, String slug, String logoUrl, String tagline) {}
    /** page: the clinic's published public page (photos, about, doctors' profiles and hours). */
    public record ClinicDetail(ClinicCard clinic, List<ScheduleService.DoctorView> doctors, PublicViews.PublicClinicPage page) {}

    static final int PAGE_SIZE = 20;

    private final MongoTemplate mongo;
    private final ScheduleService schedules;
    private final PatientService patientService;
    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final PatientBookingService booking;
    private final ProfileService profiles;

    public DirectoryService(MongoTemplate mongo, ScheduleService schedules, PatientService patientService, PatientRepository patients,
                            PatientClinicLinkRepository links, PatientBookingService booking, ProfileService profiles) {
        this.profiles = profiles;
        this.mongo = mongo;
        this.schedules = schedules;
        this.patientService = patientService;
        this.patients = patients;
        this.links = links;
        this.booking = booking;
    }

    public PageResult<ClinicCard> search(String userId, String city, String area, String specialty, String q, boolean bookableOnly, int page) {
        Map<String, Organization> orgs = activeOrganizations();
        if (orgs.isEmpty()) return new PageResult<>(List.of(), page, PAGE_SIZE, 0);
        Criteria c = listedCriteria(orgs.keySet());
        if (hasText(city)) c = c.and("address.city").regex("^\\s*" + Pattern.quote(city.trim()) + "\\s*$", "i");
        if (hasText(area)) c = c.and("address.area").regex(Pattern.quote(area.trim()), "i");
        if (hasText(specialty)) {
            c = c.orOperator(Criteria.where("specialtyCode").is(specialty.trim()), Criteria.where("extraSpecialtyCodes").is(specialty.trim()));
        }
        if (hasText(q)) c = c.and("name").regex(Pattern.quote(q.trim()), "i");
        Set<String> connected = connectedClinics(userId);
        // The list is small per city; doctor/price details are computed per clinic.
        List<ClinicCard> all = new ArrayList<>();
        List<Clinic> found = mongo.find(new Query(c).with(Sort.by("name")).limit(500), Clinic.class);
        Map<String, ClinicProfile> pages = profiles.profilesFor(found.stream().map(Clinic::getId).toList());
        for (Clinic cl : found) {
            var card = card(cl, orgs.get(cl.getOrganizationId()), bookableDoctors(cl.getId()), connected.contains(cl.getId()), pages.get(cl.getId()));
            if (!bookableOnly || card.bookableDoctors() > 0) all.add(card);
        }
        // Clinics that take online bookings first, then by name.
        all.sort(Comparator.comparing((ClinicCard x) -> x.bookableDoctors() == 0).thenComparing(ClinicCard::name, String.CASE_INSENSITIVE_ORDER));
        int p = Math.max(0, page);
        int from = Math.min(all.size(), p * PAGE_SIZE);
        return new PageResult<>(all.subList(from, Math.min(all.size(), from + PAGE_SIZE)), p, PAGE_SIZE, all.size());
    }

    /** Cities that have at least one listed clinic, for the filter list. */
    public List<String> cities() {
        Map<String, Organization> orgs = activeOrganizations();
        if (orgs.isEmpty()) return List.of();
        TreeMap<String, String> byKey = new TreeMap<>();
        mongo.findDistinct(new Query(listedCriteria(orgs.keySet())), "address.city", Clinic.class, String.class).forEach(x -> {
            if (hasText(x)) byKey.putIfAbsent(x.trim().toLowerCase(Locale.ROOT), x.trim());
        });
        return new ArrayList<>(byKey.values());
    }

    public ClinicDetail clinic(String userId, String clinicId) {
        Clinic cl = listedClinic(clinicId);
        var doctors = bookableDoctors(clinicId);
        var org = mongo.findById(cl.getOrganizationId(), Organization.class);
        var page = profiles.publishedPage(cl, org);
        var profile = profiles.profilesFor(List.of(clinicId)).get(clinicId);
        return new ClinicDetail(card(cl, org, doctors, connectedClinics(userId).contains(clinicId), profile), doctors, page);
    }

    public List<ScheduleService.Slot> availability(String clinicId, String doctorId, LocalDate from, LocalDate to) {
        listedClinic(clinicId);
        requireBookableDoctor(clinicId, doctorId);
        return schedules.availability(clinicId, doctorId, from, to, true);
    }

    /** consentToShare must be true unless the patient is already connected to this clinic. */
    public PatientBookingService.BookingResult book(String userId, String clinicId, String doctorId, Instant startAt, String reason,
                                                    boolean consentToShare, String idempotencyKey) {
        return book(userId, clinicId, doctorId, startAt, reason, consentToShare, false, idempotencyKey, 0);
    }

    public PatientBookingService.BookingResult book(String userId, String clinicId, String doctorId, Instant startAt, String reason,
                                                    boolean consentToShare, boolean whatsappOptIn, String idempotencyKey) {
        return book(userId, clinicId, doctorId, startAt, reason, consentToShare, whatsappOptIn, idempotencyKey, 0);
    }

    public PatientBookingService.BookingResult book(String userId, String clinicId, String doctorId, Instant startAt, String reason,
                                                    boolean consentToShare, boolean whatsappOptIn, String idempotencyKey, int redeemPoints) {
        listedClinic(clinicId);
        requireBookableDoctor(clinicId, doctorId);
        if (!connectedClinics(userId).contains(clinicId)) {
            if (!consentToShare) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Agree to share your profile with this clinic to book.");
            }
            patientService.connectSelf(userId, clinicId, whatsappOptIn);
        } else if (whatsappOptIn) {
            patientService.connectSelf(userId, clinicId, true);
        }
        return booking.book(userId, clinicId, doctorId, startAt, reason, idempotencyKey, redeemPoints);
    }

    // ---------------------------------------------------------------------------------------------

    private Map<String, Organization> activeOrganizations() {
        Map<String, Organization> out = new HashMap<>();
        mongo.find(new Query(Criteria.where("status").is(OrganizationStatus.ACTIVE)), Organization.class).forEach(o -> out.put(o.getId(), o));
        return out;
    }

    private static Criteria listedCriteria(Collection<String> orgIds) {
        return Criteria.where("organizationId").in(orgIds).and("listedInDirectory").ne(false)
                .and("status").is(OrganizationStatus.ACTIVE);
    }

    private Clinic listedClinic(String clinicId) {
        Clinic cl = mongo.findById(clinicId, Clinic.class);
        Organization org = cl == null ? null : mongo.findById(cl.getOrganizationId(), Organization.class);
        if (cl == null || !cl.listed() || cl.getStatus() != OrganizationStatus.ACTIVE || org == null || org.getStatus() != OrganizationStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found.");
        }
        return cl;
    }

    private List<ScheduleService.DoctorView> bookableDoctors(String clinicId) {
        return schedules.doctors(clinicId).stream().filter(ScheduleService.DoctorView::allowPatientBooking).toList();
    }

    private void requireBookableDoctor(String clinicId, String doctorId) {
        if (bookableDoctors(clinicId).stream().noneMatch(d -> d.userId().equals(doctorId))) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_IN_CLINIC, "This doctor doesn't take online bookings at this clinic.");
        }
    }

    private Set<String> connectedClinics(String userId) {
        var p = patients.findByPlatformUserId(userId);
        if (p.isEmpty()) return Set.of();
        Set<String> out = new HashSet<>();
        links.findByPatientIdAndStatus(p.get().getId(), "ACTIVE").forEach(l -> out.add(l.getClinicId()));
        return out;
    }

    private static ClinicCard card(Clinic c, Organization org, List<ScheduleService.DoctorView> doctors, boolean connected, ClinicProfile profile) {
        var pub = profile == null ? null : profile.getPublished();
        long lowestFee = doctors.stream().mapToLong(ScheduleService.DoctorView::consultationFeeMinor).filter(f -> f > 0).min().orElse(0);
        long lowestOnline = doctors.stream().filter(d -> d.consultationFeeMinor() > 0)
                .mapToLong(ScheduleService.DoctorView::onlinePriceMinor).min().orElse(0);
        int bestDiscount = doctors.stream().mapToInt(ScheduleService.DoctorView::onlineDiscountPercent).max().orElse(0);
        var a = c.getAddress();
        return new ClinicCard(c.getId(), c.getName(), org == null ? null : org.getName(),
                a == null ? null : a.getCity(), a == null ? null : a.getArea(), a == null ? null : a.getStreet(),
                c.getContact() == null ? null : c.getContact().getPhone(), c.getSpecialtyCode(), c.getCurrency(), c.getTimezone(),
                doctors.size(), lowestFee, lowestOnline, bestDiscount, connected,
                c.getExtraSpecialtyCodes() == null ? List.of() : c.getExtraSpecialtyCodes(),
                profile == null ? null : profile.getSlug(), pub == null ? null : ProfileImageService.url(pub.getLogoId()),
                pub == null ? null : pub.getTagline());
    }

    private static boolean hasText(String s) { return s != null && !s.isBlank(); }
}
