package com.smartclinic.profiles;

import com.smartclinic.appointments.domain.DoctorSchedule;
import com.smartclinic.appointments.repo.DoctorScheduleRepository;
import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.profiles.PublicViews.*;
import com.smartclinic.specialty.Specialties;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.domain.Organization;
import com.smartclinic.tenancy.domain.OrganizationStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Doctor and clinic public profiles: edit a draft, preview it as patients will see it, publish.
 * Photos are optional. A hidden clinic (not listed) has no public page.
 */
@Service
public class ProfileService {
    static final Pattern SLUG = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 ()-]{6,20}$");
    private static final Set<String> RESERVED_SLUGS = Set.of("admin", "api", "login", "register", "me", "settings", "app", "www", "c",
            "clinic", "clinics", "help", "support", "public", "static", "assets");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DoctorProfileRepository doctorProfiles;
    private final ClinicProfileRepository clinicProfiles;
    private final ProfileImageService images;
    private final ClinicRepository clinics;
    private final OrganizationRepository orgs;
    private final ClinicMembershipRepository members;
    private final PlatformUserRepository users;
    private final ScheduleService schedules;
    private final DoctorScheduleRepository scheduleRepo;
    private final AuditService audit;
    private final ObjectMapper mapper;

    public ProfileService(DoctorProfileRepository doctorProfiles, ClinicProfileRepository clinicProfiles, ProfileImageService images,
                          ClinicRepository clinics, OrganizationRepository orgs, ClinicMembershipRepository members,
                          PlatformUserRepository users, ScheduleService schedules, DoctorScheduleRepository scheduleRepo,
                          AuditService audit, ObjectMapper mapper) {
        this.doctorProfiles = doctorProfiles;
        this.clinicProfiles = clinicProfiles;
        this.images = images;
        this.clinics = clinics;
        this.orgs = orgs;
        this.members = members;
        this.users = users;
        this.schedules = schedules;
        this.scheduleRepo = scheduleRepo;
        this.audit = audit;
        this.mapper = mapper;
    }

    // ── Doctor profile ───────────────────────────────────────────────────────────────────────────

    public DoctorProfileView doctorView(String userId) {
        requireDoctorAccount(userId);
        return doctorView(doctorProfile(userId));
    }

    public DoctorProfileView saveDoctorDraft(String userId, DoctorProfile.Content in) {
        requireDoctorAccount(userId);
        var p = doctorProfile(userId);
        var c = cleanDoctor(in);
        c.setPhotoId(p.getDraft().getPhotoId()); // the photo is changed through its own endpoints
        p.setDraft(c);
        return doctorView(doctorProfiles.save(p));
    }

    public DoctorProfileView setDoctorPhoto(String userId, MultipartFile file) {
        requireDoctorAccount(userId);
        var p = doctorProfile(userId);
        if (p.getId() == null) p = doctorProfiles.save(p);
        var img = images.store(ProfileImage.OwnerType.DOCTOR, userId, file);
        p.getDraft().setPhotoId(img.getId());
        p = doctorProfiles.save(p);
        cleanupDoctorImages(p);
        return doctorView(p);
    }

    public DoctorProfileView removeDoctorPhoto(String userId) {
        requireDoctorAccount(userId);
        var p = doctorProfile(userId);
        p.getDraft().setPhotoId(null);
        p = doctorProfiles.save(p);
        cleanupDoctorImages(p);
        return doctorView(p);
    }

    public DoctorProfileView publishDoctor(String userId) {
        requireDoctorAccount(userId);
        var p = doctorProfile(userId);
        p.setPublished(copy(p.getDraft(), DoctorProfile.Content.class));
        p.setPublishedAt(Instant.now());
        p = doctorProfiles.save(p);
        cleanupDoctorImages(p);
        audit.recordAs(userId, "DOCTOR_PROFILE_PUBLISHED", "DoctorProfile", p.getId(), AuditOutcome.SUCCESS, Map.of());
        return doctorView(p);
    }

    /** The doctor's card exactly as patients will see it after publishing (at the given clinic, for fee and hours). */
    public PublicDoctor previewDoctor(String userId, String clinicId) {
        requireDoctorAccount(userId);
        ScheduleService.DoctorView dv = null;
        List<Hours> hours = List.of();
        if (clinicId != null && members.findByClinicIdAndUserIdAndStatus(clinicId, userId, MembershipStatus.ACTIVE).isPresent()) {
            dv = schedules.doctors(clinicId).stream().filter(d -> d.userId().equals(userId)).findFirst().orElse(null);
            hours = scheduleRepo.findByClinicIdAndDoctorId(clinicId, userId).map(ProfileService::hours).orElse(List.of());
        }
        String accountName = users.findById(userId).map(u -> u.getDisplayName()).orElse(null);
        return doctorCard(userId, accountName, doctorProfile(userId).getDraft(), dv, hours);
    }

    // ── Clinic profile ───────────────────────────────────────────────────────────────────────────

    public ClinicProfileView clinicView(TenantContext ctx) {
        var clinic = tenantClinic(ctx);
        return clinicView(clinic, clinicProfile(clinic));
    }

    public ClinicProfileView saveClinicDraft(TenantContext ctx, ClinicProfile.Content in) {
        var clinic = tenantClinic(ctx);
        var p = clinicProfile(clinic);
        var c = cleanClinic(in);
        c.setLogoId(p.getDraft().getLogoId());
        c.setCoverId(p.getDraft().getCoverId());
        p.setDraft(c);
        return clinicView(clinic, clinicProfiles.save(p));
    }

    public ClinicProfileView setSlug(TenantContext ctx, String slug) {
        var clinic = tenantClinic(ctx);
        var p = clinicProfile(clinic);
        String s = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        if (!SLUG.matcher(s).matches() || RESERVED_SLUGS.contains(s)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "Use 3–40 English letters, numbers and dashes for the web address (no dash at the start or end).");
        }
        var other = clinicProfiles.findBySlug(s);
        if (other.isPresent() && !other.get().getClinicId().equals(clinic.getId())) {
            throw new BusinessException(ErrorCode.SLUG_TAKEN, "That web address is already used by another clinic. Try another one.");
        }
        p.setSlug(s);
        try {
            p = clinicProfiles.save(p);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.SLUG_TAKEN, "That web address is already used by another clinic. Try another one.");
        }
        audit.record("CLINIC_SLUG_CHANGED", "Clinic", clinic.getId(), AuditOutcome.SUCCESS, Map.of("slug", s));
        return clinicView(clinic, p);
    }

    public ClinicProfileView setClinicImage(TenantContext ctx, String kind, MultipartFile file) {
        var clinic = tenantClinic(ctx);
        var p = clinicProfile(clinic);
        var img = images.store(ProfileImage.OwnerType.CLINIC, clinic.getId(), file);
        if ("cover".equals(kind)) p.getDraft().setCoverId(img.getId()); else p.getDraft().setLogoId(img.getId());
        p = clinicProfiles.save(p);
        cleanupClinicImages(p);
        return clinicView(clinic, p);
    }

    public ClinicProfileView removeClinicImage(TenantContext ctx, String kind) {
        var clinic = tenantClinic(ctx);
        var p = clinicProfile(clinic);
        if ("cover".equals(kind)) p.getDraft().setCoverId(null); else p.getDraft().setLogoId(null);
        p = clinicProfiles.save(p);
        cleanupClinicImages(p);
        return clinicView(clinic, p);
    }

    public ClinicProfileView publishClinic(TenantContext ctx) {
        var clinic = tenantClinic(ctx);
        var p = clinicProfile(clinic);
        p.setPublished(copy(p.getDraft(), ClinicProfile.Content.class));
        p.setPublishedAt(Instant.now());
        p = clinicProfiles.save(p);
        // The directory filter reads the clinic's published extra specialties.
        clinic.setExtraSpecialtyCodes(new ArrayList<>(p.getPublished().getSpecialtyCodes()));
        clinic = clinics.save(clinic);
        cleanupClinicImages(p);
        audit.record("CLINIC_PROFILE_PUBLISHED", "Clinic", clinic.getId(), AuditOutcome.SUCCESS, Map.of());
        return clinicView(clinic, p);
    }

    /** The clinic page as it will look once published (the viewer's own doctor draft is shown too). */
    public PublicClinicPage previewClinic(TenantContext ctx) {
        var clinic = tenantClinic(ctx);
        var org = orgs.findById(clinic.getOrganizationId()).orElse(null);
        return page(clinic, org, clinicProfile(clinic), true, ctx.userId());
    }

    /** Clinic logo/name/address and the doctor's published title, name and specialty, for printouts. */
    public PrintHeader printHeader(String clinicId, String doctorId) {
        var clinic = clinicId == null ? null : clinics.findById(clinicId).orElse(null);
        if (clinic == null) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found.");
        var cp = clinicProfiles.findByClinicId(clinic.getId()).map(ClinicProfile::getPublished).orElse(null);
        DoctorProfile.Content dp = null;
        String accountName = null;
        if (doctorId != null && members.findByClinicIdAndUserIdAndStatus(clinic.getId(), doctorId, MembershipStatus.ACTIVE).isPresent()) {
            dp = doctorProfiles.findByUserId(doctorId).map(DoctorProfile::getPublished).orElse(null);
            accountName = users.findById(doctorId).map(u -> u.getDisplayName()).orElse(null);
        }
        var a = clinic.getAddress();
        String address = a == null ? null : String.join(", ", java.util.stream.Stream.of(a.getStreet(), a.getArea(), a.getCity())
                .filter(x -> x != null && !x.isBlank()).toList());
        String phone = firstText(cp == null ? null : cp.getPhone(), clinic.getContact() == null ? null : clinic.getContact().getPhone());
        return new PrintHeader(clinic.getName(), cp == null ? null : ProfileImageService.url(cp.getLogoId()), address, phone,
                dp == null ? null : dp.getTitle(), firstText(dp == null ? null : dp.getDisplayName(), accountName),
                dp == null ? null : dp.getSpecialtyCode(), dp == null ? null : dp.getHeadline(),
                dp == null ? List.of() : dp.getEducation());
    }

    // ── Public ───────────────────────────────────────────────────────────────────────────────────

    public PublicClinicPage publicPage(String slug) {
        var p = slug == null ? Optional.<ClinicProfile>empty() : clinicProfiles.findBySlug(slug.trim().toLowerCase(Locale.ROOT));
        var clinic = p.flatMap(x -> clinics.findById(x.getClinicId())).orElse(null);
        var org = clinic == null ? null : orgs.findById(clinic.getOrganizationId()).orElse(null);
        if (clinic == null || !visible(clinic, org)) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found.");
        return page(clinic, org, p.get(), false, null);
    }

    /** Published page of a listed clinic, for the directory. Creates the page address on first use. */
    public PublicClinicPage publishedPage(Clinic clinic, Organization org) {
        return page(clinic, org, clinicProfile(clinic), false, null);
    }

    public Map<String, ClinicProfile> profilesFor(Collection<String> clinicIds) {
        Map<String, ClinicProfile> out = new HashMap<>();
        clinicProfiles.findByClinicIdIn(clinicIds).forEach(p -> out.put(p.getClinicId(), p));
        return out;
    }

    public static boolean visible(Clinic c, Organization org) {
        return c != null && c.listed() && c.getStatus() == OrganizationStatus.ACTIVE && org != null && org.getStatus() == OrganizationStatus.ACTIVE;
    }

    /** Images are public only while a profile uses them (draft or published). */
    public Optional<ProfileImage> publicImage(String id) { return images.find(id); }

    public java.io.InputStream openImage(ProfileImage img) { return images.open(img); }

    // ── Building the page ────────────────────────────────────────────────────────────────────────

    private PublicClinicPage page(Clinic clinic, Organization org, ClinicProfile profile, boolean preview, String viewerUserId) {
        ClinicProfile.Content c = preview ? profile.getDraft() : profile.getPublished();
        if (c == null) c = new ClinicProfile.Content();
        var doctorViews = schedules.doctors(clinic.getId());
        Map<String, DoctorProfile> byUser = new HashMap<>();
        doctorProfiles.findByUserIdIn(doctorViews.stream().map(ScheduleService.DoctorView::userId).toList())
                .forEach(d -> byUser.put(d.getUserId(), d));
        Map<String, DoctorSchedule> sched = new HashMap<>();
        scheduleRepo.findByClinicId(clinic.getId()).forEach(s -> sched.put(s.getDoctorId(), s));
        List<PublicDoctor> doctors = new ArrayList<>();
        for (var dv : doctorViews) {
            var dp = byUser.get(dv.userId());
            DoctorProfile.Content content = dp == null ? null
                    : preview && dv.userId().equals(viewerUserId) ? dp.getDraft() : dp.getPublished();
            var s = sched.get(dv.userId());
            doctors.add(doctorCard(dv.userId(), dv.displayName(), content, dv, s == null ? List.of() : hours(s)));
        }
        // Doctors taking online bookings first.
        doctors.sort(Comparator.comparing((PublicDoctor d) -> !d.bookable()).thenComparing(d -> Objects.toString(d.name(), "")));
        var a = clinic.getAddress();
        var contact = clinic.getContact();
        List<String> specialties = new ArrayList<>(c.getSpecialtyCodes());
        return new PublicClinicPage(clinic.getId(), profile.getSlug(), clinic.getName(), org == null ? null : org.getName(),
                a == null ? null : a.getCity(), a == null ? null : a.getArea(), a == null ? null : a.getStreet(), c.getAddressNote(), c.getMapUrl(),
                firstText(c.getPhone(), contact == null ? null : contact.getPhone()), c.getWhatsapp(),
                firstText(c.getEmail(), contact == null ? null : contact.getEmail()),
                c.getTagline(), c.getAbout(), ProfileImageService.url(c.getLogoId()), ProfileImageService.url(c.getCoverId()),
                clinic.getSpecialtyCode(), specialties, c.getServices(), c.getFacilities(), c.getInsurance(), c.getWorkingHoursNote(),
                clinic.getCurrency(), clinic.getTimezone(), doctors, clinic.listed(), preview);
    }

    private static PublicDoctor doctorCard(String userId, String accountName, DoctorProfile.Content c, ScheduleService.DoctorView dv, List<Hours> hours) {
        if (c == null) c = new DoctorProfile.Content();
        String name = firstText(c.getDisplayName(), accountName);
        return new PublicDoctor(userId, c.getTitle(), name, c.getSpecialtyCode(), c.getHeadline(), c.getBio(),
                c.getEducation(), c.getExperienceYears(), c.getLanguages(), c.getServices(), ProfileImageService.url(c.getPhotoId()),
                dv != null && dv.allowPatientBooking(), dv == null ? 0 : dv.consultationFeeMinor(), dv == null ? 0 : dv.onlinePriceMinor(),
                dv == null ? 0 : dv.onlineDiscountPercent(), dv != null && dv.requirePrepayment(), dv == null ? 0 : dv.slotMinutes(), hours, dv == null ? null : dv.position());
    }

    private static List<Hours> hours(DoctorSchedule s) {
        return s.getWeekly().stream()
                .sorted(Comparator.comparing((DoctorSchedule.WeeklyBlock b) -> b.getDay()).thenComparing(DoctorSchedule.WeeklyBlock::getStart))
                .map(b -> new Hours(b.getDay().name(), b.getStart().toString(), b.getEnd().toString())).toList();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────────────────────

    private DoctorProfile doctorProfile(String userId) {
        return doctorProfiles.findByUserId(userId).orElseGet(() -> {
            var p = new DoctorProfile();
            p.setUserId(userId);
            return p;
        });
    }

    private DoctorProfileView doctorView(DoctorProfile p) {
        String accountName = users.findById(p.getUserId()).map(u -> u.getDisplayName()).orElse(null);
        return new DoctorProfileView(p.getDraft(), p.getPublished(), p.getPublishedAt(), !same(p.getDraft(), p.getPublished()),
                ProfileImageService.url(p.getDraft().getPhotoId()), accountName);
    }

    private ClinicProfile clinicProfile(Clinic clinic) {
        return clinicProfiles.findByClinicId(clinic.getId()).orElseGet(() -> {
            var p = new ClinicProfile();
            p.setClinicId(clinic.getId());
            p.setOrganizationId(clinic.getOrganizationId());
            p.setSlug(freeSlug(clinic.getName()));
            p.getDraft().setPhone(clinic.getContact() == null ? null : clinic.getContact().getPhone());
            try {
                return clinicProfiles.save(p);
            } catch (DuplicateKeyException e) { // created at the same moment by another request
                return clinicProfiles.findByClinicId(clinic.getId()).orElseThrow(() -> e);
            }
        });
    }

    private ClinicProfileView clinicView(Clinic clinic, ClinicProfile p) {
        return new ClinicProfileView(clinic.getId(), p.getSlug(), p.getDraft(), p.getPublished(), p.getPublishedAt(),
                !same(p.getDraft(), p.getPublished()), ProfileImageService.url(p.getDraft().getLogoId()),
                ProfileImageService.url(p.getDraft().getCoverId()), clinic.listed(), clinic.getName());
    }

    private Clinic tenantClinic(TenantContext ctx) {
        if (ctx.clinicId() == null) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Choose a clinic first.");
        return clinics.findByIdAndOrganizationId(ctx.clinicId(), ctx.organizationId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));
    }

    /** Doctor profiles are for doctors: accounts with the doctor role in at least one clinic. */
    private void requireDoctorAccount(String userId) {
        boolean doctor = members.findByUserIdAndStatus(userId, MembershipStatus.ACTIVE).stream()
                .anyMatch(m -> m.getRoles().contains(SystemRole.DOCTOR.name()));
        if (!doctor) throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only doctors have a public doctor profile.");
    }

    private void cleanupDoctorImages(DoctorProfile p) {
        images.deleteUnused(ProfileImage.OwnerType.DOCTOR, p.getUserId(),
                ids(p.getDraft().getPhotoId(), p.getPublished() == null ? null : p.getPublished().getPhotoId()));
    }

    private void cleanupClinicImages(ClinicProfile p) {
        var pub = p.getPublished();
        images.deleteUnused(ProfileImage.OwnerType.CLINIC, p.getClinicId(), ids(p.getDraft().getLogoId(), p.getDraft().getCoverId(),
                pub == null ? null : pub.getLogoId(), pub == null ? null : pub.getCoverId()));
    }

    private static Set<String> ids(String... ids) {
        Set<String> out = new HashSet<>();
        for (String i : ids) if (i != null) out.add(i);
        return out;
    }

    private String freeSlug(String name) {
        String base = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.length() > 30) base = base.substring(0, 30).replaceAll("-+$", "");
        if (base.length() < 3) base = "clinic";
        for (int i = 0; i < 20; i++) {
            String s = base + "-" + randomSuffix();
            if (clinicProfiles.findBySlug(s).isEmpty()) return s;
        }
        return "clinic-" + UUID.randomUUID().toString().substring(0, 12);
    }

    private static String randomSuffix() {
        String chars = "abcdefghjkmnpqrstuvwxyz23456789";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) b.append(chars.charAt(RANDOM.nextInt(chars.length())));
        return b.toString();
    }

    private boolean same(Object a, Object b) {
        if (a == null || b == null) return a == b;
        return mapper.valueToTree(a).equals(mapper.valueToTree(b));
    }

    private <T> T copy(T value, Class<T> type) { return mapper.convertValue(value, type); }

    static DoctorProfile.Content cleanDoctor(DoctorProfile.Content in) {
        if (in == null) in = new DoctorProfile.Content();
        var c = new DoctorProfile.Content();
        c.setTitle(text(in.getTitle(), 40, "title"));
        c.setDisplayName(text(in.getDisplayName(), 120, "name"));
        c.setSpecialtyCode(Specialties.requireKnown(in.getSpecialtyCode()));
        c.setHeadline(text(in.getHeadline(), 160, "headline"));
        c.setBio(text(in.getBio(), 3000, "about"));
        c.setEducation(list(in.getEducation(), 15, 200));
        Integer years = in.getExperienceYears();
        if (years != null && (years < 0 || years > 70)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Years of experience must be between 0 and 70.");
        }
        c.setExperienceYears(years);
        c.setLanguages(list(in.getLanguages(), 10, 40));
        c.setServices(list(in.getServices(), 30, 120));
        return c;
    }

    static ClinicProfile.Content cleanClinic(ClinicProfile.Content in) {
        if (in == null) in = new ClinicProfile.Content();
        var c = new ClinicProfile.Content();
        c.setTagline(text(in.getTagline(), 160, "tagline"));
        c.setAbout(text(in.getAbout(), 4000, "about"));
        c.setPhone(phone(in.getPhone()));
        c.setWhatsapp(phone(in.getWhatsapp()));
        String email = text(in.getEmail(), 160, "email");
        if (email != null && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter a valid email address.");
        }
        c.setEmail(email);
        String map = text(in.getMapUrl(), 500, "map");
        if (map != null && !map.startsWith("https://")) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The map link must start with https://");
        }
        c.setMapUrl(map);
        c.setAddressNote(text(in.getAddressNote(), 300, "address"));
        c.setSpecialtyCodes(Specialties.requireKnown(in.getSpecialtyCodes()));
        c.setServices(list(in.getServices(), 40, 120));
        c.setFacilities(list(in.getFacilities(), 20, 120));
        c.setInsurance(list(in.getInsurance(), 30, 120));
        c.setWorkingHoursNote(text(in.getWorkingHoursNote(), 300, "hours"));
        return c;
    }

    private static String text(String s, int max, String field) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        if (t.length() > max) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Some text is too long. Shorten it and try again.");
        return t;
    }

    private static String phone(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        if (!PHONE.matcher(t).matches()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter a valid phone number, e.g. +201001234567.");
        return t;
    }

    private static List<String> list(List<String> in, int maxItems, int maxLen) {
        if (in == null) return new ArrayList<>();
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String s : in) {
            String t = text(s, maxLen, "item");
            if (t != null) out.add(t);
        }
        if (out.size() > maxItems) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The list is too long. Remove some items.");
        return new ArrayList<>(out);
    }

    private static String firstText(String a, String b) { return a != null && !a.isBlank() ? a : b; }
}
