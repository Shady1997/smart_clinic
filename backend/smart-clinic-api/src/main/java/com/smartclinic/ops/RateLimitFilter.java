package com.smartclinic.ops;

import com.smartclinic.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

/**
 * Fixed-window per-IP limits on public endpoints (sign-in, registration, password reset, MFA, invitation
 * preview, payment webhooks), shared across instances through Redis. Complements the per-account login
 * lockout. If Redis is unavailable the request is allowed (availability over strictness) and logged.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {
    private final StringRedisTemplate redis;
    private final AppProperties.RateLimit cfg;

    public RateLimitFilter(StringRedisTemplate redis, AppProperties props) {
        this.redis = redis;
        this.cfg = props.rateLimit() == null ? new AppProperties.RateLimit(30, 300, true) : props.rateLimit();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return bucket(req.getRequestURI()) == null;
    }

    static String bucket(String path) {
        return RateLimitRules.bucket(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String bucket = bucket(req.getRequestURI());
        int limit = "webhook".equals(bucket) ? cfg.webhookPerMinute() : cfg.authPerMinute();
        long window = Instant.now().getEpochSecond() / 60;
        String key = "rl:" + bucket + ":" + clientIp(req) + ":" + window;
        Long count;
        try {
            count = redis.opsForValue().increment(key);
            if (count != null && count == 1) redis.expire(key, Duration.ofSeconds(90));
        } catch (RuntimeException e) {
            logger.warn("Rate limiter unavailable: " + e.getClass().getSimpleName());
            chain.doFilter(req, res);
            return;
        }
        if (count != null && count > limit) {
            res.setStatus(429);
            res.setHeader("Retry-After", String.valueOf(60 - Instant.now().getEpochSecond() % 60));
            res.setContentType("application/json");
            res.getWriter().write("{\"success\":false,\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Please wait a minute and try again.\"}}");
            return;
        }
        chain.doFilter(req, res);
    }

    String clientIp(HttpServletRequest req) {
        if (cfg.trustForwardedFor()) {
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
