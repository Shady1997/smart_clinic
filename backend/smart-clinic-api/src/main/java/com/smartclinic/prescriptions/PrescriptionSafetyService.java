package com.smartclinic.prescriptions;

import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.repo.HistoryEntryRepository;
import com.smartclinic.config.AppProperties;
import com.smartclinic.medications.Medication;
import com.smartclinic.medications.MedicationService;
import com.smartclinic.medications.SafetyEngine;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Collects everything the safety engine needs for one patient at one clinic: the draft's items, current
 * medicines (recent finalized prescriptions + "current medication" history), recorded allergies, and
 * the drug data in use. Always computed server-side; the client's view of alerts is never trusted.
 */
@Service
public class PrescriptionSafetyService {
    private final MedicationService medications;
    private final PrescriptionRepository prescriptions;
    private final HistoryEntryRepository history;
    private final int currentDays;

    public PrescriptionSafetyService(MedicationService medications, PrescriptionRepository prescriptions, HistoryEntryRepository history,
                                     AppProperties props) {
        this.medications = medications;
        this.prescriptions = prescriptions;
        this.history = history;
        this.currentDays = props.medications() == null ? 30 : props.medications().currentMedicationDays();
    }

    public Prescription.Safety check(String countryCode, String clinicId, String patientId, List<Prescription.Item> items, String excludePrescriptionId) {
        var data = medications.datasets(countryCode);
        Set<String> known = medications.knownTerms(countryCode);

        List<SafetyEngine.Item> draft = items.stream().map(i -> toEngine(i.getId(), i.getDisplayName(), i.getIngredients(), i.isVerified())).toList();

        List<SafetyEngine.Item> current = new ArrayList<>();
        List<SafetyEngine.CurrentText> unchecked = new ArrayList<>();
        int n = 0;
        Instant since = Instant.now().minus(Duration.ofDays(currentDays));
        for (Prescription p : prescriptions.findByClinicIdAndPatientIdAndStatusAndFinalizedAtAfter(clinicId, patientId, Prescription.Status.FINALIZED, since)) {
            if (p.getId().equals(excludePrescriptionId)) continue;
            for (Prescription.Item i : p.getItems()) {
                if (i.isVerified()) current.add(toEngine("current:" + (n++), i.getDisplayName(), i.getIngredients(), true));
                else unchecked.add(new SafetyEngine.CurrentText(i.getDisplayName()));
            }
        }
        List<SafetyEngine.Allergy> allergies = new ArrayList<>();
        for (HistoryEntry h : history.findByClinicIdAndPatientIdOrderByCreatedAtDesc(clinicId, patientId)) {
            if (h.getStatus() != HistoryEntry.Status.ACTIVE) continue;
            if (h.getCategory() == HistoryCategory.ALLERGY) {
                allergies.add(new SafetyEngine.Allergy(h.getId(), h.getTitle()));
            } else if (h.getCategory() == HistoryCategory.CURRENT_MEDICATION) {
                // Free-text current medicine: match known ingredient names in the text, otherwise report as unchecked.
                String text = SafetyEngine.norm(h.getTitle());
                List<SafetyEngine.Ingredient> found = known.stream()
                        .filter(t -> !t.contains(" ") || text.contains(t)).filter(t -> (" " + text + " ").contains(" " + t + " "))
                        .map(t -> new SafetyEngine.Ingredient(t, List.of())).toList();
                if (found.isEmpty()) unchecked.add(new SafetyEngine.CurrentText(h.getTitle()));
                else current.add(new SafetyEngine.Item("current:" + (n++), h.getTitle(), found, true));
            }
        }

        var input = new SafetyEngine.Input(draft, current, unchecked, allergies, known,
                data.catalog() != null && data.catalog().getRecords() > 0, data.interactions() != null, data.demo());
        var alerts = SafetyEngine.check(input, medications::interactionsAmong);

        var s = new Prescription.Safety();
        s.setCheckedAt(Instant.now());
        s.setCatalogVersion(data.catalog() == null ? null : data.catalog().getVersion());
        s.setInteractionsVersion(data.interactions() == null ? null : data.interactions().getVersion());
        s.setDemoData(data.demo());
        for (var a : alerts) {
            var pa = new Prescription.Alert();
            pa.setType(a.type().name());
            pa.setLevel(a.level().name());
            pa.setCode(a.code());
            pa.setItemIds(a.itemKeys());
            pa.setParams(a.params());
            s.getAlerts().add(pa);
        }
        return s;
    }

    private static SafetyEngine.Item toEngine(String key, String name, List<Medication.Ingredient> ings, boolean verified) {
        return new SafetyEngine.Item(key, name, ings == null ? List.of()
                : ings.stream().map(i -> new SafetyEngine.Ingredient(i.getName(), i.getClasses() == null ? List.of() : i.getClasses())).toList(), verified);
    }
}
