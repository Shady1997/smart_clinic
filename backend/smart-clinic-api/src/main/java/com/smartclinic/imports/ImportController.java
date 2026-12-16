package com.smartclinic.imports;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** Upload a file with commit=false to preview (nothing saved), then the same file with commit=true to import. */
@RestController
@RequestMapping("/api/v1/imports")
public class ImportController {
    private final ImportService imports;

    public ImportController(ImportService imports) { this.imports = imports; }

    @PostMapping("/patients")
    @RequiresPermission(Permission.PATIENT_CREATE)
    public ApiResponse<ImportService.Report> patients(@RequestParam("file") MultipartFile file, @RequestParam(defaultValue = "false") boolean commit) throws IOException {
        return ApiResponse.ok(imports.run(TenantContexts.requireClinic(), ImportService.Kind.PATIENTS, file.getOriginalFilename(), file.getBytes(), commit));
    }

    @PostMapping("/appointments")
    @RequiresPermission(Permission.APPOINTMENT_CREATE)
    public ApiResponse<ImportService.Report> appointments(@RequestParam("file") MultipartFile file, @RequestParam(defaultValue = "false") boolean commit) throws IOException {
        return ApiResponse.ok(imports.run(TenantContexts.requireClinic(), ImportService.Kind.APPOINTMENTS, file.getOriginalFilename(), file.getBytes(), commit));
    }
}
