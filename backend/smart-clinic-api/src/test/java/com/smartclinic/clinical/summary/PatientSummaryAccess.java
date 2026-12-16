package com.smartclinic.clinical.summary;

import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;

import java.time.LocalDate;
import java.util.List;

/** Test access to package-private helpers. */
public final class PatientSummaryAccess {
    private PatientSummaryAccess() {}

    public static String ageText(LocalDate dob, LocalDate today) { return PatientSummaryService.ageText(dob, today); }

    public static List<PatientSummaryService.Lane> lanes(List<MedicalVisit> v, List<HistoryEntry> h) { return PatientSummaryService.lanes(v, h); }
}
