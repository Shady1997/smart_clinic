package com.smartclinic.documents.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.documents.domain.DocumentType;
import com.smartclinic.documents.domain.MedicalDocument;
import com.smartclinic.documents.service.DocumentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.InputStreamResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DocumentController {
    public record RemoveRequest(@NotBlank @Size(max = 500) String reason) {}

    private final DocumentService documents;

    public DocumentController(DocumentService documents) { this.documents = documents; }

    @PostMapping(value = "/patients/{patientId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.DOCUMENT_UPLOAD)
    public ApiResponse<MedicalDocument> upload(@PathVariable String patientId,
                                               @RequestPart("file") MultipartFile file,
                                               @RequestParam DocumentType documentType,
                                               @RequestParam(required = false) @Size(max = 200) String title,
                                               @RequestParam(required = false) @Size(max = 2000) String description,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate takenOn,
                                               @RequestParam(required = false) String visitId,
                                               @RequestParam(required = false) String orderId) {
        return ApiResponse.ok(documents.upload(TenantContexts.requireClinic(), patientId, file,
                new DocumentService.UploadInput(documentType, title, description, takenOn, visitId, orderId)));
    }

    @GetMapping("/patients/{patientId}/documents")
    @RequiresPermission(Permission.DOCUMENT_VIEW)
    public ApiResponse<List<MedicalDocument>> list(@PathVariable String patientId,
                                                   @RequestParam(defaultValue = "false") boolean includeRemoved) {
        return ApiResponse.ok(documents.list(TenantContexts.requireClinic(), patientId, includeRemoved));
    }

    @GetMapping("/documents/{id}")
    @RequiresPermission(Permission.DOCUMENT_VIEW)
    public ApiResponse<MedicalDocument> get(@PathVariable String id) {
        return ApiResponse.ok(documents.get(TenantContexts.requireClinic(), id));
    }

    /**
     * Streams the file. Requires the bearer token (no signed public URLs), is never cached,
     * and is served with the type detected at upload plus nosniff, so browsers can't reinterpret it.
     */
    @GetMapping("/documents/{id}/content")
    @RequiresPermission(Permission.DOCUMENT_DOWNLOAD)
    public ResponseEntity<InputStreamResource> content(@PathVariable String id,
                                                       @RequestParam(defaultValue = "false") boolean download) {
        var c = documents.open(TenantContexts.requireClinic(), id, download);
        var d = c.document();
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(d.getOriginalFileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.getContentType()))
                .contentLength(d.getSizeBytes())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'")
                .body(new InputStreamResource(c.stream()));
    }

    /** Machine-extracted text. Same permission as opening the file, since it is the file's content. */
    @GetMapping("/documents/{id}/extraction")
    @RequiresPermission(Permission.DOCUMENT_DOWNLOAD)
    public ApiResponse<com.smartclinic.documents.extraction.DocumentExtraction> extraction(@PathVariable String id) {
        return ApiResponse.ok(documents.extraction(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/documents/{id}/extraction/retry")
    @RequiresPermission(Permission.DOCUMENT_UPLOAD)
    public ApiResponse<MedicalDocument> retryExtraction(@PathVariable String id) {
        return ApiResponse.ok(documents.retryExtraction(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/documents/{id}/entered-in-error")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<MedicalDocument> remove(@PathVariable String id, @Valid @RequestBody RemoveRequest r) {
        return ApiResponse.ok(documents.markEnteredInError(TenantContexts.requireClinic(), id, r.reason()));
    }
}
