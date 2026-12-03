package com.smartclinic.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartclinic.authorization.TenantContexts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * When an organization's subscription has EXPIRED, new work is paused but nothing is locked away:
 * - all reads (GET), searches and exports keep working;
 * - finishing and communicating stay allowed: finalizing visits and prescriptions, answering follow-up
 *   escalations and messages, replying in open paid chats, handling appointments already booked;
 * - patient-portal (/me), sign-in, notifications, billing and payment endpoints are never blocked.
 * Everything else that writes (new patients, visits, uploads, AI, …) gets 402 SUBSCRIPTION_REQUIRED.
 */
@Component
public class SubscriptionGuard implements HandlerInterceptor {

    private final Entitlements entitlements;
    private final ObjectMapper mapper;

    public SubscriptionGuard(Entitlements entitlements, ObjectMapper mapper) {
        this.entitlements = entitlements;
        this.mapper = mapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        if (ExpiryWritePolicy.allowed(req.getMethod(), req.getRequestURI())) return true;
        var ctx = TenantContexts.find();
        if (ctx.isEmpty() || ctx.get().organizationId() == null) return true;
        if (entitlements.writable(ctx.get().organizationId())) return true;
        res.setStatus(402);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(res.getOutputStream(), Map.of("success", false,
                "error", Map.of("code", "SUBSCRIPTION_REQUIRED",
                        "message", "Your subscription has expired. Records remain available; renew to add new work.")));
        return false;
    }

}
