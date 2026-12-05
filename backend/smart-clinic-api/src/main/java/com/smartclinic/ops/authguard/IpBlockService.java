package com.smartclinic.ops.authguard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Counts failed sign-ins / sign-ups per public IP and blocks the IP after too many (kept in Redis, shared by all API instances). */
@Service
public class IpBlockService {
    static final String COUNT = "authguard:count:";
    static final String BLOCK = "authguard:block:";
    private static final Logger log = LoggerFactory.getLogger(IpBlockService.class);

    public record BlockedIp(String ip, Instant blockedAt, Instant until, int attempts) {}

    private final StringRedisTemplate redis;
    private final AuthProtectionProperties props;

    public IpBlockService(StringRedisTemplate redis, AuthProtectionProperties props) {
        this.redis = redis;
        this.props = props;
    }

    /**
     * Not counted or blocked: addresses in AUTH_IP_ALLOWLIST, and private/local addresses (your own network, or
     * Docker's gateway when the app is opened on the same computer) — only public internet IPs are blocked.
     */
    public boolean allowlisted(String ip) { return ip != null && (props.allowed().contains(ip) || isPrivate(ip)); }

    static boolean isPrivate(String ip) {
        if (ip == null || !ip.matches("[0-9a-fA-F.:]{2,45}")) return false; // literal addresses only: never a DNS lookup
        try {
            var a = java.net.InetAddress.getByName(ip);
            if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()) return true;
            byte[] b = a.getAddress();
            return b.length == 16 && (b[0] & 0xfe) == 0xfc; // IPv6 unique-local fc00::/7
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }

    /** Seconds left on the block, or 0 when the IP isn't blocked. */
    public long secondsBlocked(String ip) {
        Long ttl = redis.getExpire(BLOCK + ip);
        return ttl == null || ttl <= 0 ? 0 : ttl;
    }

    /** Records one failed attempt; returns true when this attempt made the IP blocked. */
    public boolean recordFailure(String ip) {
        if (ip == null || allowlisted(ip)) return false;
        String key = COUNT + ip;
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1) redis.expire(key, props.windowOrDefault());
        if (n != null && n >= props.max()) {
            Instant now = Instant.now();
            redis.opsForValue().set(BLOCK + ip, now.getEpochSecond() + "|" + n, props.blockOrDefault());
            redis.delete(key);
            log.warn("Blocked IP {} for {} after {} failed sign-in/sign-up attempts", ip, props.blockOrDefault(), n);
            return true;
        }
        return false;
    }

    public List<BlockedIp> blocked() {
        List<BlockedIp> out = new ArrayList<>();
        try (var cursor = redis.scan(ScanOptions.scanOptions().match(BLOCK + "*").count(500).build())) {
            cursor.forEachRemaining(key -> {
                String v = redis.opsForValue().get(key);
                Long ttl = redis.getExpire(key);
                if (v == null || ttl == null || ttl <= 0) return;
                String[] parts = v.split("\\|");
                Instant at = Instant.ofEpochSecond(Long.parseLong(parts[0]));
                int attempts = parts.length > 1 ? Integer.parseInt(parts[1]) : props.max();
                out.add(new BlockedIp(key.substring(BLOCK.length()), at, Instant.now().plus(Duration.ofSeconds(ttl)), attempts));
            });
        }
        out.sort(Comparator.comparing(BlockedIp::blockedAt).reversed());
        return out;
    }

    public void unblock(String ip) {
        redis.delete(List.of(BLOCK + ip, COUNT + ip));
        log.info("Unblocked IP {}", ip);
    }
}
