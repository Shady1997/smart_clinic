package com.smartclinic.charting;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Specialty charts on the patient record: teeth, growth, vaccinations and the body diagram. */
@RestController
@RequestMapping("/api/v1")
public class ChartingController {
    public record DentitionRequest(DentalChart.Dentition dentition) {}
    public record StatusRequest(BodyMark.Status status) {}
    public record ScheduleRequest(String name, List<VaccineSchedule.Dose> doses) {}

    private final DentalService dental;
    private final GrowthService growth;
    private final VaccineService vaccines;
    private final BodyMarkService marks;

    public ChartingController(DentalService dental, GrowthService growth, VaccineService vaccines, BodyMarkService marks) {
        this.dental = dental;
        this.growth = growth;
        this.vaccines = vaccines;
        this.marks = marks;
    }

    @GetMapping("/patients/{patientId}/dental")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<DentalChart> dental(@PathVariable String patientId) { return ApiResponse.ok(dental.get(TenantContexts.requireClinic(), patientId)); }

    @PutMapping("/patients/{patientId}/dental/teeth/{tooth}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<DentalChart> tooth(@PathVariable String patientId, @PathVariable String tooth, @RequestBody DentalService.ToothInput in) {
        return ApiResponse.ok(dental.setTooth(TenantContexts.requireClinic(), patientId, tooth, in));
    }

    @PutMapping("/patients/{patientId}/dental/dentition")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<DentalChart> dentition(@PathVariable String patientId, @RequestBody DentitionRequest r) {
        return ApiResponse.ok(dental.setDentition(TenantContexts.requireClinic(), patientId, r.dentition()));
    }

    @GetMapping("/patients/{patientId}/growth")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<GrowthService.GrowthView> growth(@PathVariable String patientId) { return ApiResponse.ok(growth.view(TenantContexts.requireClinic(), patientId)); }

    @PostMapping("/patients/{patientId}/growth")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<GrowthMeasurement> measure(@PathVariable String patientId, @RequestBody GrowthService.MeasurementInput in) {
        return ApiResponse.ok(growth.add(TenantContexts.requireClinic(), patientId, in));
    }

    @DeleteMapping("/patients/{patientId}/growth/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<Void> unmeasure(@PathVariable String patientId, @PathVariable String id) {
        growth.remove(TenantContexts.requireClinic(), patientId, id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/patients/{patientId}/vaccinations")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<VaccineService.Card> vaccinations(@PathVariable String patientId) { return ApiResponse.ok(vaccines.card(TenantContexts.requireClinic(), patientId)); }

    @PostMapping("/patients/{patientId}/vaccinations")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<Vaccination> vaccinate(@PathVariable String patientId, @RequestBody VaccineService.RecordInput in) {
        return ApiResponse.ok(vaccines.record(TenantContexts.requireClinic(), patientId, in));
    }

    @DeleteMapping("/patients/{patientId}/vaccinations/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<Void> unvaccinate(@PathVariable String patientId, @PathVariable String id) {
        vaccines.remove(TenantContexts.requireClinic(), patientId, id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/vaccine-schedule")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<VaccineSchedule> schedule() { return ApiResponse.ok(vaccines.schedule(TenantContexts.requireClinic())); }

    @PutMapping("/vaccine-schedule")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<VaccineSchedule> saveSchedule(@RequestBody ScheduleRequest r) {
        return ApiResponse.ok(vaccines.saveSchedule(TenantContexts.requireClinic(), r.name(), r.doses()));
    }

    @GetMapping("/patients/{patientId}/body-marks")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<BodyMark>> marks(@PathVariable String patientId, @RequestParam(defaultValue = "false") boolean all) {
        return ApiResponse.ok(marks.list(TenantContexts.requireClinic(), patientId, all));
    }

    @PostMapping("/patients/{patientId}/body-marks")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<BodyMark> mark(@PathVariable String patientId, @RequestBody BodyMarkService.MarkInput in) {
        return ApiResponse.ok(marks.add(TenantContexts.requireClinic(), patientId, in));
    }

    @PostMapping("/patients/{patientId}/body-marks/{id}/status")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<BodyMark> markStatus(@PathVariable String patientId, @PathVariable String id, @RequestBody StatusRequest r) {
        return ApiResponse.ok(marks.setStatus(TenantContexts.requireClinic(), patientId, id, r.status()));
    }
}
