package com.smartclinic.privacy;

import com.smartclinic.admin.AdminGuard;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class DataRightsController {
    public record DeletionRequest(String reason) {}
    public record NoteRequest(String note) {}

    private final DataRightsService service;
    private final AdminGuard admin;

    public DataRightsController(DataRightsService service, AdminGuard admin) {
        this.service = service;
        this.admin = admin;
    }

    /** Everything held about the signed-in person, as a JSON download. */
    @GetMapping("/me/data-export")
    public ResponseEntity<Map<String, Object>> export() {
        var data = service.export(CurrentUser.require().userId());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("smart-clinic-my-data-" + LocalDate.now() + ".json").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.APPLICATION_JSON).body(data);
    }

    @PostMapping("/me/deletion-request")
    public ApiResponse<DataRequest> requestDeletion(@RequestBody(required = false) DeletionRequest r) {
        return ApiResponse.ok(service.requestDeletion(CurrentUser.require().userId(), r == null ? null : r.reason()));
    }

    @PostMapping("/me/deletion-request/cancel")
    public ApiResponse<DataRequest> cancelDeletion() {
        return ApiResponse.ok(service.cancelDeletion(CurrentUser.require().userId()));
    }

    @GetMapping("/me/data-requests")
    public ApiResponse<List<DataRequest>> mine() {
        return ApiResponse.ok(service.myRequests(CurrentUser.require().userId()));
    }

    @GetMapping("/admin/data-requests")
    public ApiResponse<List<DataRequest>> pending() {
        admin.require();
        return ApiResponse.ok(service.pending());
    }

    @PostMapping("/admin/data-requests/{id}/complete")
    public ApiResponse<DataRequest> complete(@PathVariable String id, @RequestBody NoteRequest r) {
        return ApiResponse.ok(service.complete(id, admin.require().userId(), r.note()));
    }

    @PostMapping("/admin/data-requests/{id}/reject")
    public ApiResponse<DataRequest> reject(@PathVariable String id, @RequestBody NoteRequest r) {
        return ApiResponse.ok(service.reject(id, admin.require().userId(), r.note()));
    }
}
