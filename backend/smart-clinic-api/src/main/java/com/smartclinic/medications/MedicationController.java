package com.smartclinic.medications;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.service.CurrentUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1")
public class MedicationController {
    private final MedicationService medications;
    private final MedicationImporter importer;

    public MedicationController(MedicationService medications, MedicationImporter importer) {
        this.medications = medications;
        this.importer = importer;
    }

    @GetMapping("/medications/search")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<List<Medication>> search(@RequestParam String q) {
        return ApiResponse.ok(medications.search(TenantContexts.requireClinic().countryCode(), q));
    }

    @GetMapping("/medications/{id}")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<Medication> get(@PathVariable String id) {
        return ApiResponse.ok(medications.get(TenantContexts.requireClinic().countryCode(), id));
    }

    @GetMapping("/medications/{id}/alternatives")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<List<Medication>> alternatives(@PathVariable String id) {
        return ApiResponse.ok(medications.alternatives(TenantContexts.requireClinic().countryCode(), id));
    }

    @GetMapping("/medications/datasets")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<MedicationService.DatasetInfo> datasets() {
        return ApiResponse.ok(medications.datasets(TenantContexts.requireClinic().countryCode()));
    }

    /** Platform administrators load licensed national drug data. */
    @PostMapping("/admin/medications/import")
    public ApiResponse<MedicationImporter.Result> importMedications(@RequestPart("file") MultipartFile file, @RequestParam String country,
                                                                    @RequestParam String source, @RequestParam String version,
                                                                    @RequestParam(defaultValue = "false") boolean demo) throws Exception {
        var user = requireAdmin();
        try (var r = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            return ApiResponse.ok(importer.importMedications(country.toUpperCase(Locale.ROOT), r, source, version, demo, user));
        }
    }

    @PostMapping("/admin/interactions/import")
    public ApiResponse<MedicationImporter.Result> importInteractions(@RequestPart("file") MultipartFile file, @RequestParam String source,
                                                                     @RequestParam String version, @RequestParam(defaultValue = "false") boolean demo) throws Exception {
        var user = requireAdmin();
        try (var r = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            return ApiResponse.ok(importer.importInteractions(r, source, version, demo, user));
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.smartclinic.admin.AdminGuard adminGuard;

    private String requireAdmin() {
        return adminGuard.require().userId();
    }
}
