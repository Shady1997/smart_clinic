package com.smartclinic.charting;

import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.patients.domain.Gender;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/** Date of birth, sex and the clinic's "today", after checking the patient belongs to the clinic. */
@Component
public class PatientFacts {
    public record Facts(String patientId, String name, LocalDate dateOfBirth, Gender gender, LocalDate today) {}

    private final ClinicalAccess access;
    private final PatientClinicLinkRepository links;
    private final PatientRepository patients;
    private final ClinicRepository clinics;

    public PatientFacts(ClinicalAccess access, PatientClinicLinkRepository links, PatientRepository patients, ClinicRepository clinics) {
        this.access = access;
        this.links = links;
        this.patients = patients;
        this.clinics = clinics;
    }

    public Facts of(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        var link = links.findByClinicIdAndPatientId(ctx.clinicId(), patientId).orElse(null);
        var p = patients.findById(patientId).orElse(null);
        LocalDate dob = link != null && link.getDateOfBirth() != null ? link.getDateOfBirth()
                : p != null && p.getIdentity() != null ? p.getIdentity().getDateOfBirth() : null;
        Gender g = p != null && p.getIdentity() != null && p.getIdentity().getGender() != null ? p.getIdentity().getGender() : Gender.UNSPECIFIED;
        String name = link != null && link.getDemographics() != null ? link.getDemographics().getFullName() : null;
        return new Facts(patientId, name, dob, g, today(ctx.clinicId()));
    }

    public LocalDate today(String clinicId) {
        ZoneId zone = clinics.findById(clinicId).map(c -> {
            try { return ZoneId.of(c.getTimezone()); } catch (Exception e) { return ZoneId.of("Africa/Cairo"); }
        }).orElse(ZoneId.of("Africa/Cairo"));
        return LocalDate.now(zone);
    }
}
