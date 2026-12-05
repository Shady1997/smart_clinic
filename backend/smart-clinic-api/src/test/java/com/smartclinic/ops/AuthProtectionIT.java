package com.smartclinic.ops;

import com.smartclinic.ops.authguard.CaptchaVerifier;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** reCAPTCHA on sign-in/sign-up and blocking a public IP after too many failed attempts. */
@TestPropertySource(properties = {
        "app.auth-protection.enabled=true",
        "app.auth-protection.max-attempts=10",
        "app.auth-protection.window=PT15M",
        "app.auth-protection.block-duration=PT1H",
        "app.auth-protection.allowlist=198.51.100.200",
        "app.auth-protection.captcha.enabled=true",
        "app.auth-protection.captcha.site-key=test-site-key",
        "app.auth-protection.captcha.secret-key=test-secret"})
class AuthProtectionIT extends IntegrationTestBase {
    @MockitoBean CaptchaVerifier captcha;

    private static MockHttpServletRequestBuilder from(String ip, MockHttpServletRequestBuilder b) {
        return b.with(r -> { r.setRemoteAddr(ip); return r; });
    }

    private MockHttpServletRequestBuilder login(String ip, String email, String password, String token) {
        var b = from(ip, post("/api/v1/auth/login")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
        return token == null ? b : b.header("X-Captcha-Token", token);
    }

    @Test
    void signInNeedsTheRobotCheckAndThePublicConfigShowsOnlyTheSiteKey() throws Exception {
        when(captcha.verify(eq("good"), any())).thenReturn(CaptchaVerifier.Result.OK);
        when(captcha.verify(eq("bad"), any())).thenReturn(CaptchaVerifier.Result.FAILED);
        when(captcha.verify(isNull(), any())).thenReturn(CaptchaVerifier.Result.FAILED);

        mvc.perform(get("/api/v1/public/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.captcha.enabled").value(true))
                .andExpect(jsonPath("$.data.captcha.siteKey").value("test-site-key"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("test-secret"))));

        String email = uniqueEmail("captcha");
        mvc.perform(from("203.0.113.10", post("/api/v1/auth/register")).contentType(MediaType.APPLICATION_JSON).header("X-Captcha-Token", "good")
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Robot Check\",\"userType\":\"PATIENT\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk());
        mvc.perform(login("203.0.113.10", email, PASSWORD, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CAPTCHA_FAILED"));
        mvc.perform(login("203.0.113.10", email, PASSWORD, "bad")).andExpect(status().isBadRequest());
        mvc.perform(login("203.0.113.10", email, PASSWORD, "good")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
    }

    @Test
    void tenFailedAttemptsBlockThatIpButNotOthersAndSuccessfulSignInsDoNotCount() throws Exception {
        when(captcha.verify(any(), any())).thenReturn(CaptchaVerifier.Result.OK);
        String email = uniqueEmail("block");
        mvc.perform(from("203.0.113.20", post("/api/v1/auth/register")).contentType(MediaType.APPLICATION_JSON).header("X-Captcha-Token", "t")
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Block Test\",\"userType\":\"PATIENT\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()); // attempt 1 (sign-ups count)

        // A clinic signing in many times from one office IP is fine.
        for (int i = 0; i < 12; i++) mvc.perform(login("203.0.113.21", email, PASSWORD, "t")).andExpect(status().isOk());

        for (int i = 2; i <= 10; i++) {
            mvc.perform(login("203.0.113.20", uniqueEmail("nobody"), "wrong-password-1", "t")).andExpect(status().is4xxClientError());
        }
        // 11th request: blocked — even with the right password.
        mvc.perform(login("203.0.113.20", email, PASSWORD, "t")).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("IP_BLOCKED"))
                .andExpect(header().exists("Retry-After"));
        mvc.perform(from("203.0.113.20", post("/api/v1/auth/register")).contentType(MediaType.APPLICATION_JSON).header("X-Captcha-Token", "t")
                .content("{\"email\":\"x@example.com\",\"password\":\"%s\",\"displayName\":\"X\",\"userType\":\"PATIENT\"}".formatted(PASSWORD)))
                .andExpect(status().isTooManyRequests());
        // Another IP is unaffected.
        mvc.perform(login("203.0.113.22", email, PASSWORD, "t")).andExpect(status().isOk());

        // The platform admin sees and lifts the block.
        String admin = platformAdminToken();
        mvc.perform(authed(get("/api/v1/admin/blocked-ips"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.ip == '203.0.113.20')]").exists());
        mvc.perform(authed(delete("/api/v1/admin/blocked-ips/203.0.113.20"), admin)).andExpect(status().isOk());
        mvc.perform(login("203.0.113.20", email, PASSWORD, "t")).andExpect(status().isOk());
    }

    @Test
    void allowlistedIpIsNeverBlocked() throws Exception {
        when(captcha.verify(any(), any())).thenReturn(CaptchaVerifier.Result.OK);
        for (int i = 0; i < 12; i++) {
            mvc.perform(login("198.51.100.200", uniqueEmail("nobody"), "wrong-password-1", "t")).andExpect(status().is4xxClientError())
                    .andExpect(jsonPath("$.error.code").value(org.hamcrest.Matchers.not("IP_BLOCKED")));
        }
    }

    private String platformAdminToken() throws Exception {
        String email = "platform.admin@smartclinic.test";
        mvc.perform(from("198.51.100.200", post("/api/v1/auth/register")).contentType(MediaType.APPLICATION_JSON).header("X-Captcha-Token", "t")
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Admin\",\"userType\":\"DOCTOR\"}".formatted(email, PASSWORD)));
        String body = mvc.perform(login("198.51.100.200", email, PASSWORD, "t")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.data.accessToken");
    }
}
