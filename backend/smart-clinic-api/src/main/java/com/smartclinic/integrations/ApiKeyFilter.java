package com.smartclinic.integrations;

import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.identity.service.AuthUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Authenticates calls to /api/integration/** and /fhir/** with an API key (Authorization: Bearer sck_… or X-Api-Key),
 * limits each key to its requests per minute, and binds the key's clinic as the tenant context. Staff sign-in tokens
 * are not accepted on these paths, and API keys are not accepted anywhere else.
 */
@Component
public class ApiKeyFilter extends OncePerRequestFilter {
    private final ApiKeyService keys;
    private final StringRedisTemplate redis;

    public ApiKeyFilter(ApiKeyService keys, StringRedisTemplate redis) {
        this.keys = keys;
        this.redis = redis;
    }

    static boolean integrationPath(String path) {
        return path.startsWith("/api/integration/") || (path.startsWith("/fhir/") && !path.equals("/fhir/r4/metadata"));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) { return !integrationPath(req.getRequestURI()); }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        SecurityContextHolder.clearContext(); // a staff token on these paths gives no access
        String secret = req.getHeader("X-Api-Key");
        String auth = req.getHeader("Authorization");
        if (secret == null && auth != null && auth.startsWith("Bearer ")) secret = auth.substring(7).trim();
        var ctx = keys.authenticate(secret, req.getRemoteAddr());
        if (ctx.isPresent()) {
            var c = ctx.get();
            if (overLimit(c.keyId())) {
                res.setStatus(429);
                res.setHeader("Retry-After", String.valueOf(60 - Instant.now().getEpochSecond() % 60));
                res.setContentType("application/json");
                res.getWriter().write("{\"success\":false,\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests for this API key. Wait a minute.\"}}");
                return;
            }
            var principal = new AuthUser("apikey:" + c.keyId(), "integration:" + c.keyName(), false, true);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, List.of(new SimpleGrantedAuthority("ROLE_INTEGRATION"))));
            req.setAttribute(IntegrationContext.ATTR, c);
            TenantContexts.bindVerified(c.tenant());
        }
        chain.doFilter(req, res);
    }

    private boolean overLimit(String keyId) {
        try {
            String k = "rl:apikey:" + keyId + ":" + Instant.now().getEpochSecond() / 60;
            Long n = redis.opsForValue().increment(k);
            if (n != null && n == 1) redis.expire(k, Duration.ofSeconds(90));
            return n != null && n > keys.perMinute(keyId);
        } catch (RuntimeException e) {
            return false; // the limiter being down must not stop integrations
        }
    }
}
