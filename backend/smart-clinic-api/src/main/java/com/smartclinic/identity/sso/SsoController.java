package com.smartclinic.identity.sso;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.web.RefreshCookies;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
public class SsoController {
    static final String BROWSER_COOKIE = "sc_sso";

    private final SsoService sso;
    private final RefreshCookies cookies;
    private final AppProperties props;

    public SsoController(SsoService sso, RefreshCookies cookies, AppProperties props) {
        this.sso = sso;
        this.cookies = cookies;
        this.props = props;
    }

    @GetMapping("/api/v1/auth/sso/lookup")
    public ApiResponse<SsoService.Lookup> lookup(@RequestParam String email) { return ApiResponse.ok(sso.lookup(email)); }

    /** The browser goes here; we send it on to the organization's identity provider. */
    @GetMapping("/api/v1/auth/sso/start")
    public void start(@RequestParam String email, HttpServletResponse res) throws IOException {
        try {
            var s = sso.start(email);
            res.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(BROWSER_COOKIE, s.browserCookie()).httpOnly(true)
                    .secure(props.security().refreshCookieSecure()).sameSite("Lax").path("/api/v1/auth/sso").maxAge(SsoService.STATE_TTL).build().toString());
            res.sendRedirect(s.redirectUrl());
        } catch (BusinessException e) {
            back(res, e.getMessage());
        }
    }

    /** The identity provider sends the browser back here. */
    @GetMapping("/api/v1/auth/sso/callback")
    public void callback(@RequestParam(required = false) String code, @RequestParam(required = false) String state,
                         @RequestParam(required = false) String error,
                         @CookieValue(value = BROWSER_COOKIE, required = false) String browser,
                         @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String ua, HttpServletResponse res) throws IOException {
        res.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(BROWSER_COOKIE, "").path("/api/v1/auth/sso").maxAge(0).build().toString());
        if (error != null) {
            back(res, "Sign-in was cancelled.");
            return;
        }
        try {
            var done = sso.finish(code, state, browser, ua);
            cookies.set(res, done.tokens().refreshToken());
            res.sendRedirect(base() + "/");
        } catch (BusinessException e) {
            back(res, e.getMessage());
        }
    }

    @GetMapping("/api/v1/organization/sso")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Map<String, Object>> config() {
        var c = sso.config(TenantContexts.require());
        return ApiResponse.ok(view(c));
    }

    @PutMapping("/api/v1/organization/sso")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Map<String, Object>> save(@RequestBody SsoService.ConfigInput in) {
        return ApiResponse.ok(view(sso.save(TenantContexts.require(), in)));
    }

    @PostMapping("/api/v1/organization/sso/test")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Map<String, String>> test() { return ApiResponse.ok(sso.test(TenantContexts.require())); }

    private Map<String, Object> view(SsoConfig c) {
        var m = new java.util.LinkedHashMap<String, Object>();
        m.put("enabled", c.isEnabled());
        m.put("issuer", c.getIssuer());
        m.put("clientId", c.getClientId());
        m.put("hasSecret", c.hasSecret());
        m.put("emailDomains", c.getEmailDomains());
        m.put("trustIdpMfa", c.isTrustIdpMfa());
        m.put("requireSso", c.isRequireSso());
        m.put("buttonLabel", c.getButtonLabel());
        m.put("redirectUri", sso.redirectUri());
        return m;
    }

    private void back(HttpServletResponse res, String message) throws IOException {
        res.sendRedirect(base() + "/login?sso_error=" + URLEncoder.encode(message, StandardCharsets.UTF_8));
    }

    private String base() {
        String b = props.web() == null || props.web().baseUrl() == null ? "" : props.web().baseUrl();
        return b.replaceAll("/+$", "");
    }
}
