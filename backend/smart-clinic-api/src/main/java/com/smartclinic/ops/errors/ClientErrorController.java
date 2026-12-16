package com.smartclinic.ops.errors;

import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

/**
 * Browser errors from the web app (window.onerror / unhandled promise rejections), forwarded to GlitchTip.
 * Public (an error can happen before sign-in) and rate-limited per IP (RateLimitRules, bucket "client").
 */
@RestController
@RequestMapping("/api/v1/public/client-errors")
public class ClientErrorController {
    private final ErrorReporter reporter;

    public ClientErrorController(ErrorReporter reporter) { this.reporter = reporter; }

    @GetMapping("/enabled")
    public ApiResponse<Boolean> enabled() { return ApiResponse.ok(reporter.enabled()); }

    @PostMapping
    public ApiResponse<Void> report(@RequestBody ErrorReporter.ClientError e) {
        reporter.reportClient(e);
        return ApiResponse.ok(null);
    }
}
