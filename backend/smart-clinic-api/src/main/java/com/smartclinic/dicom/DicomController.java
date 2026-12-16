package com.smartclinic.dicom;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class DicomController {
    private final DicomService dicom;

    public DicomController(DicomService dicom) { this.dicom = dicom; }

    @GetMapping("/dicom/status")
    public ApiResponse<Map<String, Boolean>> status() { return ApiResponse.ok(Map.of("enabled", dicom.enabled())); }

    @PostMapping("/documents/{id}/viewer")
    @RequiresPermission(Permission.DOCUMENT_VIEW)
    public ApiResponse<DicomService.ViewerLinks> open(@PathVariable String id, HttpServletRequest req, HttpServletResponse res) {
        var opened = dicom.openViewer(TenantContexts.requireClinic(), id);
        boolean https = req.isSecure() || "https".equalsIgnoreCase(req.getHeader("X-Forwarded-Proto"));
        res.addHeader("Set-Cookie", ResponseCookie.from(DicomService.COOKIE, opened.getValue()).httpOnly(true).secure(https)
                .sameSite("Strict").path("/").maxAge(DicomService.PASS_TTL).build().toString());
        return ApiResponse.ok(opened.getKey());
    }

    /** Called by nginx (auth_request) for every request to the viewer and the image archive. */
    @GetMapping("/dicom/authorize")
    public void authorize(HttpServletRequest req, HttpServletResponse res) {
        String pass = req.getCookies() == null ? null : Arrays.stream(req.getCookies()).filter(c -> DicomService.COOKIE.equals(c.getName()))
                .map(Cookie::getValue).findFirst().orElse(null);
        res.setStatus(dicom.authorize(pass, req.getHeader("X-Original-URI")) ? 204 : 403);
    }
}
