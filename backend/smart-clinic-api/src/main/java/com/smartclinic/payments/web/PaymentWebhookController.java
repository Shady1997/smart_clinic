package com.smartclinic.payments.web;

import com.smartclinic.payments.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Public provider callbacks (SC-147/148). No user session: authenticity comes only from the provider
 * signature, verified inside the gateway adapter. Invalid signatures get 400; everything verified gets
 * 200 (including duplicates) so providers stop retrying.
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks")
public class PaymentWebhookController {
    private final PaymentService payments;

    public PaymentWebhookController(PaymentService payments) { this.payments = payments; }

    @PostMapping("/{provider}")
    public ResponseEntity<Map<String, String>> receive(@PathVariable String provider, @RequestBody(required = false) String body,
                                                       HttpServletRequest req) {
        Map<String, String> headers = new HashMap<>();
        for (String name : Collections.list(req.getHeaderNames())) headers.put(name.toLowerCase(Locale.ROOT), req.getHeader(name));
        Map<String, String> query = new HashMap<>();
        req.getParameterMap().forEach((k, v) -> query.put(k, v.length > 0 ? v[0] : null));
        String outcome = payments.handleWebhook(provider, headers, query, body);
        return ResponseEntity.ok(Map.of("received", "true", "outcome", outcome));
    }
}
