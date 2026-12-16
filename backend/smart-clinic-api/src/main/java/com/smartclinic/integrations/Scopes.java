package com.smartclinic.integrations;

import com.smartclinic.authorization.Permission;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What an API key may do, and the permissions each scope gives inside the clinic. */
public final class Scopes {
    public static final String PATIENTS_READ = "patients.read";
    public static final String PATIENTS_WRITE = "patients.write";
    public static final String APPOINTMENTS_READ = "appointments.read";
    public static final String FHIR_READ = "fhir.read";

    public static final Map<String, Set<Permission>> PERMISSIONS = Map.of(
            PATIENTS_READ, EnumSet.of(Permission.PATIENT_VIEW),
            PATIENTS_WRITE, EnumSet.of(Permission.PATIENT_VIEW, Permission.PATIENT_CREATE, Permission.PATIENT_UPDATE),
            APPOINTMENTS_READ, EnumSet.of(Permission.APPOINTMENT_VIEW),
            FHIR_READ, EnumSet.of(Permission.PATIENT_VIEW, Permission.MEDICAL_HISTORY_VIEW, Permission.APPOINTMENT_VIEW));

    public static final List<String> ALL = List.of(PATIENTS_READ, PATIENTS_WRITE, APPOINTMENTS_READ, FHIR_READ);

    private Scopes() {}

    public static Set<Permission> permissions(List<String> scopes) {
        Set<Permission> out = EnumSet.noneOf(Permission.class);
        for (String s : scopes) out.addAll(PERMISSIONS.getOrDefault(s, Set.of()));
        return out;
    }
}
