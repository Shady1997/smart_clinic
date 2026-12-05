package com.smartclinic.ops.authguard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;

/**
 * Checks a Google reCAPTCHA response token with Google. A token that passed may be used once more from the same
 * IP within two minutes (sign-up is followed straight away by the automatic sign-in with the same token).
 */
@Component
public class CaptchaVerifier {
    public enum Result { OK, FAILED, UNAVAILABLE }
    static final int MAX_USES = 2;
    private static final Logger log = LoggerFactory.getLogger(CaptchaVerifier.class);

    private final AuthProtectionProperties props;
    private final StringRedisTemplate redis;
    private final RestClient http;

    public CaptchaVerifier(AuthProtectionProperties props, StringRedisTemplate redis) {
        this.props = props;
        this.redis = redis;
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(Duration.ofSeconds(8));
        this.http = RestClient.builder().requestFactory(f).build();
    }

    public Result verify(String token, String ip) {
        if (token == null || token.isBlank() || token.length() > 4000) return Result.FAILED;
        String key = "authguard:captcha:" + sha256(token);
        try {
            String seen = redis.opsForValue().get(key);
            if (seen != null) {
                String[] parts = seen.split("\\|", 2);
                if (parts.length == 2 && parts[1].equals(ip) && Integer.parseInt(parts[0]) < MAX_USES) {
                    redis.opsForValue().set(key, (Integer.parseInt(parts[0]) + 1) + "|" + ip, Duration.ofMinutes(2));
                    return Result.OK;
                }
                return Result.FAILED;
            }
        } catch (RuntimeException e) {
            log.warn("Captcha cache unavailable: {}", e.getClass().getSimpleName());
        }
        Map<?, ?> body;
        try {
            var form = new LinkedMultiValueMap<String, String>();
            form.add("secret", props.captcha().secretKey());
            form.add("response", token);
            if (ip != null) form.add("remoteip", ip);
            body = http.post().uri(props.captcha().url()).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                    .retrieve().body(Map.class);
        } catch (RuntimeException e) {
            log.warn("reCAPTCHA check failed to reach Google: {}", e.getClass().getSimpleName());
            return Result.UNAVAILABLE;
        }
        boolean ok = body != null && Boolean.TRUE.equals(body.get("success"));
        if (!ok) {
            log.info("reCAPTCHA rejected: {}", body == null ? "no answer" : body.get("error-codes"));
            return Result.FAILED;
        }
        try {
            redis.opsForValue().set(key, "1|" + ip, Duration.ofMinutes(2));
        } catch (RuntimeException ignored) {
            // the token simply can't be reused
        }
        return Result.OK;
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
