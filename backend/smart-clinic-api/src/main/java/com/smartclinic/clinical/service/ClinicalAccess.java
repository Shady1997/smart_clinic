package com.smartclinic.clinical.service;

import com.smartclinic.authorization.TenantContext;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.patients.service.PatientService;
import org.springframework.stereotype.Component;

/** Shared guards for the clinical module: the patient must be linked to the active clinic. */
@Component
public class ClinicalAccess {
    private final PatientService patients;
    private final PlatformUserRepository users;

    public ClinicalAccess(PatientService patients, PlatformUserRepository users) {
        this.patients = patients;
        this.users = users;
    }

    public void requirePatient(TenantContext ctx, String patientId) {
        patients.assertLinked(ctx, patientId);
    }

    public String displayName(String userId) {
        return users.findById(userId).map(u -> u.getDisplayName()).orElse(null);
    }
}
