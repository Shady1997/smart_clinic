package com.smartclinic.patients.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.ratelimit.AttemptLimiter;
import com.smartclinic.patients.consent.ConsentMethod;
import com.smartclinic.patients.consent.ConsentService;
import com.smartclinic.patients.consent.ConsentType;
import com.smartclinic.patients.consent.PatientShareCodeRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import java.time.Duration;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.model.Digits;
import com.smartclinic.patients.domain.*;
import com.smartclinic.patients.identity.NationalIdParsers;
import com.smartclinic.patients.identity.ParsedNationalId;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Every method takes the resolved TenantContext and only ever reaches a patient
 * through a PatientClinicLink of the active clinic (blueprint 4.6 and 5.2).
 */
@Service
public class PatientService {
    public record PatientInput(String fullName, String phone, String email, LocalDate dateOfBirth, Gender gender,
                               String nationalId, String city, String addressDetails, String preferredLanguage,
                               String emergencyContactName, String emergencyContactPhone, boolean confirmNotDuplicate,
                               Boolean whatsappOptIn) {}
    public record PatientView(String id, String medicalRecordNumber, Demographics demographics, LocalDate dateOfBirth,
                              Gender gender, String nationalIdMasked, RegistrationSource linkSource, Instant linkedAt,
                              Long version, List<String> tags) {}
    public record PatientSummary(String id, String medicalRecordNumber, String fullName, String phone,
                                 LocalDate dateOfBirth, List<String> tags) {}
    public record DuplicateCandidate(String id, String medicalRecordNumber, String fullName, LocalDate dateOfBirth) {}
    public record LookupResult(boolean linkedInThisClinic, String patientId) {}

    private static final String ACTIVE = "ACTIVE";

    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final NationalIdParsers idParsers;
    private final FieldEncryptor crypto;
    private final ClinicSequenceService sequences;
    private final MongoTemplate mongo;
    private final AuditService audit;
    private final PatientShareCodeRepository shareCodes;
    private final ConsentService consents;
    private final AttemptLimiter limiter;
    private final OrganizationRepository orgs;
    private final com.smartclinic.notifications.NotificationService notifications;
    private final com.smartclinic.tenancy.repo.ClinicRepository clinicRepo;

    public PatientService(PatientRepository patients, PatientClinicLinkRepository links, NationalIdParsers idParsers,
                          FieldEncryptor crypto, ClinicSequenceService sequences, MongoTemplate mongo,
                          AuditService audit, PatientShareCodeRepository shareCodes, ConsentService consents,
                          AttemptLimiter limiter, OrganizationRepository orgs,
                          com.smartclinic.notifications.NotificationService notifications,
                          com.smartclinic.tenancy.repo.ClinicRepository clinicRepo) {
        this.notifications = notifications;
        this.clinicRepo = clinicRepo;
        this.shareCodes = shareCodes;
        this.consents = consents;
        this.limiter = limiter;
        this.orgs = orgs;
        this.patients = patients;
        this.links = links;
        this.idParsers = idParsers;
        this.crypto = crypto;
        this.sequences = sequences;
        this.mongo = mongo;
        this.audit = audit;
    }

    /** Workflow C steps 1–4: register from clinic, de-duplicate, validate ID, link or create. */
    @Transactional
    public PatientView register(TenantContext ctx, PatientInput in) {
        ParsedNationalId nid = in.nationalId() == null || in.nationalId().isBlank()
                ? null : idParsers.parse(ctx.countryCode(), in.nationalId());

        LocalDate dob = in.dateOfBirth();
        Gender gender = in.gender() == null ? Gender.UNSPECIFIED : in.gender();
        if (nid != null && nid.dateOfBirth() != null) {
            if (dob != null && !dob.equals(nid.dateOfBirth())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "The date of birth does not match the national ID.");
            }
            dob = nid.dateOfBirth();
            if (gender == Gender.UNSPECIFIED && nid.gender() != null) gender = nid.gender();
        }

        Patient patient;
        boolean linkedExisting = false;
        if (nid != null) {
            String hash = crypto.searchHash(ctx.countryCode(), nid.normalized());
            patient = patients.findByIdentityNationalIdSearchHash(hash).orElse(null);
            if (patient != null) {
                var existing = links.findByClinicIdAndPatientId(ctx.clinicId(), patient.getId());
                if (existing.isPresent()) {
                    throw new BusinessException(ErrorCode.PATIENT_ALREADY_LINKED,
                            "This patient is already registered in this clinic.",
                            Map.of("patientId", patient.getId()));
                }
                // Known platform identity: link it. Only identity is shared; other clinics' records stay private.
                linkedExisting = true;
            } else {
                patient = newPatient(ctx.countryCode(), nid, hash, dob, gender);
            }
        } else {
            if (!in.confirmNotDuplicate()) {
                var dupes = clinicDuplicates(ctx.clinicId(), in.fullName(), normalizePhone(in.phone()), dob);
                if (!dupes.isEmpty()) {
                    throw new BusinessException(ErrorCode.POSSIBLE_DUPLICATE_PATIENT,
                            "A patient with similar details already exists in this clinic.", dupes);
                }
            }
            patient = newPatient(null, null, null, dob, gender);
        }

        var link = new PatientClinicLink();
        link.setPatientId(patient.getId());
        link.setOrganizationId(ctx.organizationId());
        link.setClinicId(ctx.clinicId());
        link.setMedicalRecordNumber(String.format("MRN-%06d", sequences.next(ctx.clinicId(), "mrn")));
        link.setDemographics(demographics(in));
        link.setSearchName(searchKey(in.fullName()));
        link.setDateOfBirth(dob);
        link.setLinkSource(RegistrationSource.CLINIC_REGISTRATION);
        link = links.save(link);

        audit.record("PATIENT_REGISTERED", "Patient", patient.getId(), AuditOutcome.SUCCESS,
                Map.of("linkedExistingIdentity", linkedExisting));
        return view(patient, link);
    }

    public PageResult<PatientSummary> search(TenantContext ctx, String query, int page, int size) {
        return search(ctx, query, null, page, size);
    }

    public PageResult<PatientSummary> search(TenantContext ctx, String query, String tag, int page, int size) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(ACTIVE);
        if (tag != null && !tag.isBlank()) c = c.and("tags").is(tag.strip());
        if (query != null && !query.isBlank()) {
            String q = Digits.toAscii(query.trim());
            if (q.matches("^\\+?[0-9 ]{6,}$")) {
                c = c.and("demographics.phone").regex("^" + Pattern.quote(normalizePhone(q)));
            } else if (q.toUpperCase(Locale.ROOT).startsWith("MRN-")) {
                c = c.and("medicalRecordNumber").is(q.toUpperCase(Locale.ROOT));
            } else {
                c = c.and("searchName").regex("^" + Pattern.quote(searchKey(q)));
            }
        }
        var base = new Query(c);
        long total = mongo.count(base, PatientClinicLink.class);
        var pageQuery = new Query(c).with(Sort.by("searchName")).skip((long) page * size).limit(size);
        var items = mongo.find(pageQuery, PatientClinicLink.class).stream()
                .map(l -> new PatientSummary(l.getPatientId(), l.getMedicalRecordNumber(),
                        l.getDemographics().getFullName(), l.getDemographics().getPhone(), l.getDateOfBirth(),
                        l.getTags() == null ? List.of() : l.getTags()))
                .toList();
        return new PageResult<>(items, page, size, total);
    }

    /** Sets the record's labels (at most 10, each up to 30 characters). */
    public PatientView setTags(TenantContext ctx, String patientId, List<String> tags) {
        var link = requireLink(ctx, patientId);
        var clean = new java.util.LinkedHashSet<String>();
        for (String t : tags == null ? List.<String>of() : tags) {
            if (t == null || t.isBlank()) continue;
            String v = t.strip().replaceAll("\\s+", " ");
            if (v.length() > 30) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "A label can have up to 30 characters.");
            clean.add(v);
        }
        if (clean.size() > 10) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "A patient can have up to 10 labels.");
        link.setTags(new java.util.ArrayList<>(clean));
        link = links.save(link);
        audit.record("PATIENT_TAGS_SET", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("count", clean.size()));
        return view(patients.findById(patientId).orElseThrow(PatientService::notFound), link);
    }

    /** Labels used in this clinic, most used first (for suggestions and the filter). */
    public List<String> clinicTags(TenantContext ctx) {
        var agg = org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation(
                org.springframework.data.mongodb.core.aggregation.Aggregation.match(Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(ACTIVE)),
                org.springframework.data.mongodb.core.aggregation.Aggregation.unwind("tags"),
                org.springframework.data.mongodb.core.aggregation.Aggregation.group("tags").count().as("n"),
                org.springframework.data.mongodb.core.aggregation.Aggregation.sort(Sort.by(Sort.Direction.DESC, "n")),
                org.springframework.data.mongodb.core.aggregation.Aggregation.limit(50));
        return mongo.aggregate(agg, PatientClinicLink.class, Map.class).getMappedResults().stream().map(m -> String.valueOf(m.get("_id"))).toList();
    }

    public PatientView get(TenantContext ctx, String patientId) {
        var link = requireLink(ctx, patientId);
        var patient = patients.findById(patientId).orElseThrow(PatientService::notFound);
        audit.record("PATIENT_VIEWED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of());
        return view(patient, link);
    }

    public PatientView update(TenantContext ctx, String patientId, PatientInput in, Long expectedVersion) {
        var link = requireLink(ctx, patientId);
        if (expectedVersion != null && !expectedVersion.equals(link.getVersion())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                    "This record was changed by someone else. Reload and try again.");
        }
        link.setDemographics(demographics(in));
        link.setSearchName(searchKey(in.fullName()));
        link = links.save(link);
        audit.record("PATIENT_UPDATED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of());
        return view(patients.findById(patientId).orElseThrow(PatientService::notFound), link);
    }

    /** POST-only lookup so identity numbers never appear in URLs or access logs. */
    public LookupResult lookupByNationalId(TenantContext ctx, String nationalId) {
        var nid = idParsers.parse(ctx.countryCode(), nationalId);
        String hash = crypto.searchHash(ctx.countryCode(), nid.normalized());
        audit.record("PATIENT_NATIONAL_ID_LOOKUP", "Patient", null, AuditOutcome.SUCCESS, Map.of());
        return patients.findByIdentityNationalIdSearchHash(hash)
                .flatMap(p -> links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), p.getId(), ACTIVE))
                .map(l -> new LookupResult(true, l.getPatientId()))
                .orElse(new LookupResult(false, null));
    }

    /**
     * Connects a self-registered patient to the active clinic using the code the patient issued
     * from their portal (SC-040/SC-047). The clinic receives a copy of the patient's own profile.
     */
    @Transactional
    public PatientView connectByShareCode(TenantContext ctx, String rawCode, boolean confirmNotDuplicate) {
        String limitKey = "sharecode:" + ctx.userId();
        if (limiter.isBlocked(limitKey, 10)) {
            throw new BusinessException(ErrorCode.RATE_LIMITED, "Too many attempts. Try again in 15 minutes.");
        }
        var org = orgs.findById(ctx.organizationId()).orElseThrow();
        if (!org.getSettings().isAllowPatientSelfRegistration()) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "This organization does not accept patient-connected profiles.");
        }
        String normalized = Digits.toAscii(rawCode).replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        var code = shareCodes.findByCodeHash(Tokens.sha256(normalized))
                .filter(c -> c.getUsedAt() == null && c.getExpiresAt().isAfter(Instant.now()))
                .orElse(null);
        if (code == null) {
            limiter.recordFailure(limitKey, Duration.ofMinutes(15));
            audit.record("PATIENT_SHARE_CODE", "Patient", null, AuditOutcome.FAILURE, Map.of());
            throw new BusinessException(ErrorCode.SHARE_CODE_INVALID, "This code is wrong or has expired. Ask the patient for a new one.");
        }
        var patient = patients.findById(code.getPatientId()).orElseThrow(PatientService::notFound);
        if (links.findByClinicIdAndPatientId(ctx.clinicId(), patient.getId()).isPresent()) {
            throw new BusinessException(ErrorCode.PATIENT_ALREADY_LINKED,
                    "This patient is already registered in this clinic.", Map.of("patientId", patient.getId()));
        }
        var profile = patient.getSelfProfile() == null ? new Demographics() : patient.getSelfProfile();
        if (profile.getFullName() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The patient needs to complete their profile first.");
        }
        LocalDate dob = patient.getIdentity().getDateOfBirth();
        if (!confirmNotDuplicate) {
            var dupes = clinicDuplicates(ctx.clinicId(), profile.getFullName(), normalizePhone(profile.getPhone()), dob);
            if (!dupes.isEmpty()) {
                throw new BusinessException(ErrorCode.POSSIBLE_DUPLICATE_PATIENT,
                        "A patient with similar details already exists in this clinic.", dupes);
            }
        }

        var copy = new Demographics();
        copy.setFullName(profile.getFullName());
        copy.setPhone(normalizePhone(profile.getPhone()));
        copy.setEmail(profile.getEmail());
        copy.setCity(profile.getCity());
        copy.setAddressDetails(profile.getAddressDetails());
        copy.setPreferredLanguage(profile.getPreferredLanguage());
        copy.setEmergencyContactName(profile.getEmergencyContactName());
        copy.setEmergencyContactPhone(normalizePhone(profile.getEmergencyContactPhone()));

        var consent = consents.grant(ctx.userId(), patient.getId(), ctx.organizationId(), ctx.clinicId(),
                ConsentType.CLINIC_CONNECTION, ConsentMethod.SHARE_CODE, null, code.getLanguage());

        var link = new PatientClinicLink();
        link.setPatientId(patient.getId());
        link.setOrganizationId(ctx.organizationId());
        link.setClinicId(ctx.clinicId());
        link.setMedicalRecordNumber(String.format("MRN-%06d", sequences.next(ctx.clinicId(), "mrn")));
        link.setDemographics(copy);
        link.setSearchName(searchKey(copy.getFullName()));
        link.setDateOfBirth(dob);
        link.setLinkSource(RegistrationSource.PATIENT_SHARE_CODE);
        link.setConsentReference(consent.getId());
        link = links.save(link);

        code.setUsedAt(Instant.now());
        code.setUsedByClinicId(ctx.clinicId());
        shareCodes.save(code);
        limiter.reset(limitKey);
        audit.record("PATIENT_CONNECTED_BY_SHARE_CODE", "Patient", patient.getId(), AuditOutcome.SUCCESS, Map.of());
        String clinicName = clinicRepo.findById(ctx.clinicId()).map(c -> c.getName()).orElse("");
        notifications.notify(patient.getPlatformUserId(), com.smartclinic.notifications.NotificationType.CLINIC_CONNECTED,
                null, null, Map.of("clinic", clinicName), "/me");
        return view(patient, link);
    }

    /**
     * The patient connects their own profile to a clinic they found in the directory, by booking there and
     * agreeing to share the profile (recorded as a CLINIC_CONNECTION consent given in the portal).
     * Returns the patient id. Already connected → nothing changes.
     */
    public String connectSelf(String userId, String clinicId) { return connectSelf(userId, clinicId, false); }

    /** whatsappOptIn: the patient asked for WhatsApp confirmations and reminders from this clinic. */
    public String connectSelf(String userId, String clinicId, boolean whatsappOptIn) {
        var patient = patients.findByPlatformUserId(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Create your profile first."));
        var existing = links.findByClinicIdAndPatientId(clinicId, patient.getId());
        if (existing.isPresent()) {
            if (ACTIVE.equals(existing.get().getStatus())) {
                if (whatsappOptIn && !Boolean.TRUE.equals(existing.get().getDemographics().getWhatsappOptIn())) {
                    existing.get().getDemographics().setWhatsappOptIn(true);
                    links.save(existing.get());
                }
                return patient.getId();
            }
            throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Online booking isn't available for you at this clinic. Please contact the clinic.");
        }
        var profile = patient.getSelfProfile();
        if (profile == null || profile.getFullName() == null || profile.getFullName().isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Complete your profile before connecting to a clinic.");
        }
        var clinic = clinicRepo.findById(clinicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found."));

        var copy = new Demographics();
        copy.setFullName(profile.getFullName());
        copy.setPhone(normalizePhone(profile.getPhone()));
        copy.setEmail(profile.getEmail());
        copy.setCity(profile.getCity());
        copy.setAddressDetails(profile.getAddressDetails());
        copy.setPreferredLanguage(profile.getPreferredLanguage());
        copy.setEmergencyContactName(profile.getEmergencyContactName());
        copy.setEmergencyContactPhone(normalizePhone(profile.getEmergencyContactPhone()));
        if (whatsappOptIn) copy.setWhatsappOptIn(true);

        var consent = consents.grant(userId, patient.getId(), clinic.getOrganizationId(), clinicId,
                ConsentType.CLINIC_CONNECTION, ConsentMethod.PATIENT_PORTAL, null, profile.getPreferredLanguage());

        var link = new PatientClinicLink();
        link.setPatientId(patient.getId());
        link.setOrganizationId(clinic.getOrganizationId());
        link.setClinicId(clinicId);
        link.setMedicalRecordNumber(String.format("MRN-%06d", sequences.next(clinicId, "mrn")));
        link.setDemographics(copy);
        link.setSearchName(searchKey(copy.getFullName()));
        link.setDateOfBirth(patient.getIdentity().getDateOfBirth());
        link.setLinkSource(RegistrationSource.PATIENT_ONLINE_BOOKING);
        link.setConsentReference(consent.getId());
        links.save(link);
        audit.recordScoped(userId, clinic.getOrganizationId(), clinicId, "PATIENT_CONNECTED_BY_ONLINE_BOOKING", "Patient",
                patient.getId(), AuditOutcome.SUCCESS, Map.of());
        return patient.getId();
    }

    /** For modules that act on a patient (consents, visits): verifies the active clinic is linked. */
    public void assertLinked(TenantContext ctx, String patientId) {
        requireLink(ctx, patientId);
    }

    private PatientClinicLink requireLink(TenantContext ctx, String patientId) {
        return links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, ACTIVE).orElseThrow(() -> {
            // 404 rather than 403 so identifiers from other tenants cannot be probed.
            audit.record("PATIENT_ACCESS", "Patient", patientId, AuditOutcome.DENIED, Map.of("reason", "NOT_LINKED"));
            return notFound();
        });
    }

    private Patient newPatient(String country, ParsedNationalId nid, String hash, LocalDate dob, Gender gender) {
        var p = new Patient();
        p.setRegistrationSource(RegistrationSource.CLINIC_REGISTRATION);
        p.getIdentity().setDateOfBirth(dob);
        p.getIdentity().setGender(gender);
        if (nid != null) {
            p.getIdentity().setNationalIdCountry(country);
            p.getIdentity().setNationalIdEncrypted(crypto.encrypt(nid.normalized()));
            p.getIdentity().setNationalIdSearchHash(hash);
            p.getIdentity().setNationalIdLast4(nid.normalized().substring(nid.normalized().length() - 4));
        }
        return patients.save(p);
    }

    private List<DuplicateCandidate> clinicDuplicates(String clinicId, String name, String phone, LocalDate dob) {
        Map<String, PatientClinicLink> found = new LinkedHashMap<>();
        if (phone != null) links.findTop5ByClinicIdAndDemographicsPhone(clinicId, phone).forEach(l -> found.put(l.getId(), l));
        if (dob != null) links.findTop5ByClinicIdAndSearchNameAndDateOfBirth(clinicId, searchKey(name), dob)
                .forEach(l -> found.put(l.getId(), l));
        return found.values().stream().map(l -> new DuplicateCandidate(l.getPatientId(), l.getMedicalRecordNumber(),
                l.getDemographics().getFullName(), l.getDateOfBirth())).toList();
    }

    private static Demographics demographics(PatientInput in) {
        var d = new Demographics();
        d.setFullName(in.fullName().trim());
        d.setPhone(normalizePhone(in.phone()));
        d.setEmail(in.email() == null ? null : in.email().trim().toLowerCase(Locale.ROOT));
        d.setCity(in.city());
        d.setAddressDetails(in.addressDetails());
        d.setPreferredLanguage(in.preferredLanguage());
        d.setEmergencyContactName(in.emergencyContactName());
        d.setEmergencyContactPhone(normalizePhone(in.emergencyContactPhone()));
        d.setWhatsappOptIn(Boolean.TRUE.equals(in.whatsappOptIn()) ? Boolean.TRUE : null);
        return d;
    }

    private static PatientView view(Patient p, PatientClinicLink l) {
        String masked = p.getIdentity().getNationalIdLast4() == null ? null : "••••••••••" + p.getIdentity().getNationalIdLast4();
        return new PatientView(p.getId(), l.getMedicalRecordNumber(), l.getDemographics(),
                p.getIdentity().getDateOfBirth(), p.getIdentity().getGender(), masked, l.getLinkSource(),
                l.getCreatedAt(), l.getVersion(), l.getTags() == null ? List.of() : l.getTags());
    }

    static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        return Digits.toAscii(phone).replaceAll("[^+0-9]", "");
    }

    /** Folds case and Latin diacritics and strips Arabic tashkeel/tatweel so search is forgiving. */
    static String searchKey(String name) {
        return SearchKeys.of(name);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient record was not found.");
    }
}
