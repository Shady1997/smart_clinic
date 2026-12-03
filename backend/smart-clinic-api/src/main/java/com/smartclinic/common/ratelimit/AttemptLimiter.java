package com.smartclinic.common.ratelimit;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Fixed-window failure counter in Redis. Used for login, two-step codes and patient
 * share codes. Keys are namespaced by purpose, e.g. "login:" + email.
 */
@Component
public class AttemptLimiter {
    private final StringRedisTemplate redis;

    public AttemptLimiter(StringRedisTemplate redis) { this.redis = redis; }

    public boolean isBlocked(String key, int maxAttempts) {
        String v = redis.opsForValue().get("limit:" + key);
        return v != null && Integer.parseInt(v) >= maxAttempts;
    }

    public void recordFailure(String key, Duration window) {
        Long n = redis.opsForValue().increment("limit:" + key);
        if (n != null && n == 1L) redis.expire("limit:" + key, window);
    }

    public void reset(String key) { redis.delete("limit:" + key); }
}
