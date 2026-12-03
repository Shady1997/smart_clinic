package com.smartclinic.prescriptions;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class PrescriptionController {
    public record ItemRequest(String medicationId, @Size(max = 200) String displayName, @Size(max = 100) String dose,
                              @Size(max = 60) String route, @Size(max = 100) String frequency, @Size(max = 100) String duration,
                              @Size(max = 60) String quantity, @Size(max = 500) String instructions, boolean asNeeded) {
        PrescriptionService.ItemInput toInput() {
            return new PrescriptionService.ItemInput(medicationId, displayName, dose, route, frequency, duration, quantity, instructions, asNeeded);
        }
    }
    public record UpdateRequest(@Valid @Size(max = 20) List<ItemRequest> items, @Size(max = 2000) String notes, Long version) {}
    public record Ack(String code, @Size(max = 500) String reason) {}
    public record FinalizeRequest(List<Ack> acknowledgements, Long version) {}
    public record CancelRequest(@Size(max = 500) String reason) {}

    private final PrescriptionService prescriptions;

    public PrescriptionController(PrescriptionService prescriptions) { this.prescriptions = prescriptions; }

    @PostMapping("/visits/{visitId}/prescriptions")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<Prescription> create(@PathVariable String visitId) {
        return ApiResponse.ok(prescriptions.create(TenantContexts.requireClinic(), visitId));
    }

    @GetMapping("/visits/{visitId}/prescriptions")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<Prescription>> forVisit(@PathVariable String visitId) {
        return ApiResponse.ok(prescriptions.forVisit(TenantContexts.requireClinic(), visitId));
    }

    @GetMapping("/patients/{patientId}/prescriptions")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<Prescription>> forPatient(@PathVariable String patientId) {
        return ApiResponse.ok(prescriptions.forPatient(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/prescriptions/{id}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<Prescription> get(@PathVariable String id) {
        return ApiResponse.ok(prescriptions.get(TenantContexts.requireClinic(), id));
    }

    @PutMapping("/prescriptions/{id}")
    @RequiresPermission(Permission.PRESCRIPTION_EDIT)
    public ApiResponse<Prescription> update(@PathVariable String id, @Valid @RequestBody UpdateRequest r) {
        return ApiResponse.ok(prescriptions.update(TenantContexts.requireClinic(), id,
                r.items() == null ? List.of() : r.items().stream().map(ItemRequest::toInput).toList(), r.notes(), r.version()));
    }

    @PostMapping("/prescriptions/{id}/finalize")
    @RequiresPermission(Permission.PRESCRIPTION_APPROVE)
    public ApiResponse<Prescription> finalizePrescription(@PathVariable String id, @RequestBody(required = false) FinalizeRequest r) {
        return ApiResponse.ok(prescriptions.finalizePrescription(TenantContexts.requireClinic(), id,
                r == null || r.acknowledgements() == null ? List.of()
                        : r.acknowledgements().stream().map(a -> new PrescriptionService.AckInput(a.code(), a.reason())).toList(),
                r == null ? null : r.version()));
    }

    @PostMapping("/prescriptions/{id}/cancel")
    @RequiresPermission(Permission.PRESCRIPTION_EDIT)
    public ApiResponse<Prescription> cancel(@PathVariable String id, @Valid @RequestBody(required = false) CancelRequest r) {
        var ctx = TenantContexts.requireClinic();
        return ApiResponse.ok(prescriptions.cancel(ctx, id, r == null ? null : r.reason(), ctx.has(Permission.PRESCRIPTION_APPROVE)));
    }

    @GetMapping("/me/prescriptions")
    public ApiResponse<List<Prescription>> mine() {
        return ApiResponse.ok(prescriptions.forPatientUser(CurrentUser.require().userId()));
    }

    @GetMapping("/me/prescriptions/{id}")
    public ApiResponse<Prescription> mine(@PathVariable String id) {
        return ApiResponse.ok(prescriptions.forPatientUser(CurrentUser.require().userId(), id));
    }
}
