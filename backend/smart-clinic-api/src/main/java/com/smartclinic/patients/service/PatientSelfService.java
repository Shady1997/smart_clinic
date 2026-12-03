package com.smartclinic.patients.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.patients.consent.*;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.domain.Organization;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.domain.UserType;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.patients.domain.Demographics;
import com.smartclinic.patients.domain.Gender;
import com.smartclinic.patients.domain.Patient;
import com.smartclinic.patients.domain.RegistrationSource;
import com.smartclinic.patients.repo.PatientRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * Patient self-registration (SC-040). Creates the patient-owned profile only.
 * Connecting to a clinic requires an explicit consent flow (SC-047/048) and is
 * intentionally not automatic.
 */
@Service
public class PatientSelfService {
    public record SelfProfile(String patientId, Demographics profile, LocalDate dateOfBirth, Gender gender) {}
    public record ShareCode(String code, Instant expiresAt) {}
    public record Connection(String clinicId, String clinicName, String organizationName, String city,
                             Instant connectedAt, List<ConsentView> consents) {}
    public record ConsentView(String id, ConsentType type, PatientConsent.Status status, ConsentMethod method,
                              Instant grantedAt, Instant withdrawnAt) {}

    /** Consents a patient may change from the portal. CLINIC_CONNECTION is granted only via a share code. */
    public static final Set<ConsentType> PATIENT_TOGGLEABLE = EnumSet.of(
            ConsentType.AI_PROCESSING, ConsentType.EXTERNAL_AI_PROCESSING,
            ConsentType.CROSS_CLINIC_SHARING, ConsentType.COMMUNICATIONS);
    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final Duration CODE_TTL = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PatientRepository patients;
    private final PlatformUserRepository users;
    private final AuditService audit;
    private final PatientShareCodeRepository shareCodes;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final OrganizationRepository orgs;
    private final ConsentService consents;

    public PatientSelfService(PatientRepository patients, PlatformUserRepository users, AuditService audit,
                              PatientShareCodeRepository shareCodes, PatientClinicLinkRepository links,
                              ClinicRepository clinics, OrganizationRepository orgs, ConsentService consents) {
        this.patients = patients;
        this.users = users;
        this.audit = audit;
        this.shareCodes = shareCodes;
        this.links = links;
        this.clinics = clinics;
        this.orgs = orgs;
        this.consents = consents;
    }

    /** Issues a one-time, 15-minute code. Any earlier unused code is invalidated. */
    public ShareCode issueShareCode(String userId) {
        var p = requireOwnPatient(userId);
        if (p.getSelfProfile() == null || p.getSelfProfile().getFullName() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Complete your profile before connecting to a clinic.");
        }
        shareCodes.deleteAll(shareCodes.findByPatientIdAndUsedAtIsNull(p.getId()));
        StringBuilder raw = new StringBuilder();
        for (int i = 0; i < 8; i++) raw.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        var sc = new PatientShareCode();
        sc.setCodeHash(Tokens.sha256(raw.toString()));
        sc.setPatientId(p.getId());
        sc.setPatientUserId(userId);
        sc.setLanguage(users.findById(userId).map(u -> u.getPreferredLanguage()).orElse(null));
        sc.setExpiresAt(Instant.now().plus(CODE_TTL));
        shareCodes.save(sc);
        audit.recordAs(userId, "PATIENT_SHARE_CODE_ISSUED", "Patient", p.getId(), AuditOutcome.SUCCESS, Map.of());
        return new ShareCode(raw.substring(0, 4) + "-" + raw.substring(4), sc.getExpiresAt());
    }

    public List<Connection> connections(String userId) {
        var p = patients.findByPlatformUserId(userId).orElse(null);
        if (p == null) return List.of();
        var ls = links.findByPatientIdAndStatus(p.getId(), "ACTIVE");
        Map<String, Clinic> clinicById = clinics.findAllById(ls.stream().map(l -> l.getClinicId()).toList())
                .stream().collect(Collectors.toMap(Clinic::getId, Function.identity()));
        Map<String, Organization> orgById = orgs.findAllById(ls.stream().map(l -> l.getOrganizationId()).distinct().toList())
                .stream().collect(Collectors.toMap(Organization::getId, Function.identity()));
        return ls.stream().map(l -> {
            var c = clinicById.get(l.getClinicId());
            var o = orgById.get(l.getOrganizationId());
            var cv = consents.history(p.getId(), l.getClinicId()).stream()
                    .map(x -> new ConsentView(x.getId(), x.getType(), x.getStatus(), x.getMethod(), x.getGrantedAt(), x.getWithdrawnAt()))
                    .toList();
            return new Connection(l.getClinicId(), c == null ? null : c.getName(), o == null ? null : o.getName(),
                    c == null ? null : c.getAddress().getCity(), l.getCreatedAt(), cv);
        }).toList();
    }

    /** Patient grants or withdraws a consent for one of their connected clinics. */
    public void setConsent(String userId, String clinicId, ConsentType type, boolean granted) {
        var p = requireOwnPatient(userId);
        var link = links.findByClinicIdAndPatientIdAndStatus(clinicId, p.getId(), "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.CONSENT_NOT_FOUND, "You are not connected to this clinic."));
        if (granted) {
            if (!PATIENT_TOGGLEABLE.contains(type)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This consent can't be granted here.");
            }
            String lang = users.findById(userId).map(u -> u.getPreferredLanguage()).orElse(null);
            consents.grant(userId, p.getId(), link.getOrganizationId(), clinicId, type, ConsentMethod.PATIENT_PORTAL, null, lang);
        } else {
            // Withdrawing CLINIC_CONNECTION is recorded; whether the clinic must retain existing records
            // is governed by the country retention profile, not by this switch.
            consents.withdrawActive(userId, p.getId(), clinicId, type, ConsentMethod.PATIENT_PORTAL);
        }
    }

    private Patient requireOwnPatient(String userId) {
        return patients.findByPlatformUserId(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Create your profile first."));
    }

    public Optional<SelfProfile> get(String userId) {
        return patients.findByPlatformUserId(userId).map(PatientSelfService::view);
    }

    public SelfProfile upsert(String userId, Demographics profile, LocalDate dob, Gender gender) {
        var user = users.findById(userId).orElseThrow();
        if (user.getUserType() != UserType.PATIENT) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only patient accounts have a patient profile.");
        }
        var p = patients.findByPlatformUserId(userId).orElseGet(() -> {
            var np = new Patient();
            np.setPlatformUserId(userId);
            np.setRegistrationSource(RegistrationSource.SELF_REGISTERED);
            return np;
        });
        profile.setEmail(user.getEmail());
        p.setSelfProfile(profile);
        p.getIdentity().setDateOfBirth(dob);
        p.getIdentity().setGender(gender == null ? Gender.UNSPECIFIED : gender);
        p = patients.save(p);
        audit.recordAs(userId, "PATIENT_SELF_PROFILE_SAVED", "Patient", p.getId(), AuditOutcome.SUCCESS, Map.of());
        return view(p);
    }

    private static SelfProfile view(Patient p) {
        return new SelfProfile(p.getId(), p.getSelfProfile(), p.getIdentity().getDateOfBirth(), p.getIdentity().getGender());
    }
}
