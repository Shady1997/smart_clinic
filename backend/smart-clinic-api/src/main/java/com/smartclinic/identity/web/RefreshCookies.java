package com.smartclinic.identity.web;

import com.smartclinic.config.AppProperties;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** The refresh token cookie: httpOnly, SameSite=Strict, scoped to /api/v1/auth so no other route ever receives it. */
@Component
public class RefreshCookies {
    public static final String NAME = "sc_refresh";
    private final AppProperties props;

    public RefreshCookies(AppProperties props) { this.props = props; }

    public void set(HttpServletResponse res, String value) {
        write(res, value, props.security().refreshTokenTtl());
    }

    public void clear(HttpServletResponse res) {
        write(res, "", Duration.ZERO);
    }

    private void write(HttpServletResponse res, String value, Duration maxAge) {
        res.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(props.security().refreshCookieSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build().toString());
    }
}
