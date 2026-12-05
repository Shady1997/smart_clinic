package com.smartclinic.ops.authguard;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Sign-in and sign-up protection, per public IP:
 * <ul>
 *   <li>reCAPTCHA (when configured): the request must carry a valid token in the X-Captcha-Token header;</li>
 *   <li>every failed sign-in, every sign-up and every failed captcha counts; after {@code maxAttempts} within the
 *       window the IP can't sign in or sign up for {@code blockDuration} (HTTP 429, code IP_BLOCKED).</li>
 * </ul>
 * Successful sign-ins don't count, so a whole clinic behind one internet connection can sign in normally.
 * The client IP is the one the reverse proxy vouches for (nginx/Caddy overwrite X-Forwarded-For).
 * If Redis is down, sign-in keeps working (availability over strictness).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 11)
public class AuthAbuseFilter extends OncePerRequestFilter {
    static final String LOGIN = "/api/v1/auth/login";
    static final String REGISTER = "/api/v1/auth/register";
    private static final Set<String> PATHS = Set.of(LOGIN, REGISTER);

    private final AuthProtectionProperties props;
    private final IpBlockService blocks;
    private final CaptchaVerifier captcha;

    public AuthAbuseFilter(AuthProtectionProperties props, IpBlockService blocks, CaptchaVerifier captcha) {
        this.props = props;
        this.blocks = blocks;
        this.captcha = captcha;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return !"POST".equals(req.getMethod()) || !PATHS.contains(req.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String ip = req.getRemoteAddr();
        boolean guard = props.on() && !blocks.allowlisted(ip);
        if (guard) {
            long left;
            try {
                left = blocks.secondsBlocked(ip);
            } catch (RuntimeException e) {
                logger.warn("Sign-in protection unavailable: " + e.getClass().getSimpleName());
                guard = false;
                left = 0;
            }
            if (left > 0) {
                long minutes = Math.max(1, (left + 59) / 60);
                res.setHeader("Retry-After", String.valueOf(left));
                write(res, 429, "IP_BLOCKED", "Too many failed attempts from your network. Sign-in and sign-up are blocked for "
                        + minutes + " minutes.", minutes);
                return;
            }
        }
        if (props.captchaOn()) {
            var result = captcha.verify(req.getHeader("X-Captcha-Token"), ip);
            if (result == CaptchaVerifier.Result.UNAVAILABLE) {
                write(res, 503, "CAPTCHA_UNAVAILABLE", "The robot check isn't available right now. Try again in a minute.", null);
                return;
            }
            if (result == CaptchaVerifier.Result.FAILED) {
                if (guard) count(ip);
                write(res, 400, "CAPTCHA_FAILED", "Please tick “I'm not a robot” again and retry.", null);
                return;
            }
        }
        chain.doFilter(req, res);
        if (!guard) return;
        int status = res.getStatus();
        boolean failed = REGISTER.equals(req.getRequestURI()) || (status >= 400 && status != 429 && status != 503);
        if (failed) count(ip);
    }

    private void count(String ip) {
        try {
            blocks.recordFailure(ip);
        } catch (RuntimeException e) {
            logger.warn("Sign-in protection unavailable: " + e.getClass().getSimpleName());
        }
    }

    private static void write(HttpServletResponse res, int status, String code, String message, Long minutes) throws IOException {
        if (res.isCommitted()) return;
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        String details = minutes == null ? "" : ",\"details\":{\"minutes\":" + minutes + "}";
        res.getWriter().write("{\"success\":false,\"error\":{\"code\":\"" + code + "\",\"message\":\"" + message.replace("\"", "\\\"") + "\"" + details + "}}");
    }
}
