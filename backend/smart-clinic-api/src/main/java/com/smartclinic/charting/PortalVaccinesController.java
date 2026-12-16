package com.smartclinic.charting;

import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.family.FamilyService;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/** Patient portal: the vaccination records of the signed-in patient and of the family members they look after. */
@RestController
@RequestMapping("/api/v1/me")
public class PortalVaccinesController {
    public record PersonRecords(String patientId, String name, boolean self, String clinicId, String clinicName, List<Vaccination> records) {}

    private final VaccineService vaccines;
    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final FamilyService family;

    public PortalVaccinesController(VaccineService vaccines, PatientRepository patients, PatientClinicLinkRepository links,
                                    ClinicRepository clinics, FamilyService family) {
        this.vaccines = vaccines;
        this.patients = patients;
        this.links = links;
        this.clinics = clinics;
        this.family = family;
    }

    @GetMapping("/vaccinations")
    public ApiResponse<List<PersonRecords>> mine() {
        String userId = CurrentUser.require().userId();
        List<PersonRecords> out = new ArrayList<>();
        patients.findByPlatformUserId(userId).ifPresent(p -> {
            for (var l : links.findByPatientIdAndStatus(p.getId(), "ACTIVE")) {
                var records = vaccines.forPatientAtClinic(l.getClinicId(), p.getId());
                if (!records.isEmpty()) out.add(new PersonRecords(p.getId(), l.getDemographics().getFullName(), true, l.getClinicId(),
                        clinics.findById(l.getClinicId()).map(c -> c.getName()).orElse(null), records));
            }
        });
        for (var d : family.myFamily(userId)) {
            out.add(new PersonRecords(d.patientId(), d.name(), false, d.clinicId(), d.clinicName(), vaccines.forPatientAtClinic(d.clinicId(), d.patientId())));
        }
        return ApiResponse.ok(out);
    }
}
