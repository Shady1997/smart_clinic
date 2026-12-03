package com.smartclinic.identity;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.identity.mfa.Base32;
import com.smartclinic.identity.mfa.Totp;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MfaFlowIT extends IntegrationTestBase {

    private static String currentCode(String secret) {
        return Totp.code(Base32.decode(secret), Totp.step(Instant.now().getEpochSecond()), 6);
    }

    @Test
    void fullTwoStepLifecycle() throws Exception {
        String email = uniqueEmail("mfa");
        register(email, "DOCTOR");
        var session = login(email);

        String setup = mvc.perform(authed(post("/api/v1/auth/mfa/setup"), session.token()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String secret = JsonPath.read(setup, "$.data.secret");
        assertThat((String) JsonPath.read(setup, "$.data.otpauthUri")).startsWith("otpauth://totp/");

        // A wrong code does not enable MFA.
        mvc.perform(authed(post("/api/v1/auth/mfa/enable"), session.token()).content("{\"code\":\"000000\"}"))
                .andExpect(status().isUnauthorized());

        String enableCode = currentCode(secret);
        String enabled = mvc.perform(authed(post("/api/v1/auth/mfa/enable"), session.token())
                        .cookie(session.refresh()).content("{\"code\":\"" + enableCode + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> recovery = JsonPath.read(enabled, "$.data.recoveryCodes");
        assertThat(recovery).hasSize(10);
        assertThat((String) JsonPath.read(enabled, "$.data.accessToken")).isNotBlank();

        // Password alone no longer yields tokens.
        String challenge = loginRaw(email).getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(challenge, "$.data.mfaRequired")).isTrue();
        assertThat(challenge).doesNotContain("accessToken");   // null fields are omitted from responses
        String mfaToken = JsonPath.read(challenge, "$.data.mfaToken");

        // The challenge token is not an access token.
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + mfaToken))
                .andExpect(status().isUnauthorized());
        // And an access token is not a challenge token.
        mvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"" + session.token() + "\",\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_TOKEN"));

        // The exact code used to enable MFA cannot be replayed (its time step is already consumed),
        // even if the clock has moved into the next 30-second window during the test.
        String usedCode = enableCode;
        mvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"" + mfaToken + "\",\"code\":\"" + usedCode + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("MFA_INVALID_CODE"));

        // A recovery code works exactly once (with or without the dash).
        String rc = recovery.get(0);
        mvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"" + mfaToken + "\",\"code\":\"" + rc.replace("-", "").toUpperCase() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
        mvc.perform(post("/api/v1/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"" + mfaToken + "\",\"code\":\"" + rc + "\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(authed(get("/api/v1/auth/mfa"), session.token()))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.recoveryCodesRemaining").value(9));
    }

    @Test
    void organizationPolicyBlocksSessionsWithoutTwoStep() throws Exception {
        String email = uniqueEmail("policy");
        register(email, "DOCTOR");
        var session = login(email);
        Tenant tenant = createOrganization(session.token(), "Policy Clinic");

        // Cannot require MFA for everyone before having it yourself.
        mvc.perform(scoped(put("/api/v1/organizations/" + tenant.orgId() + "/settings"), tenant)
                        .content("{\"requireMfa\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MFA_REQUIRED"));

        String secret = JsonPath.read(mvc.perform(authed(post("/api/v1/auth/mfa/setup"), session.token()))
                .andReturn().getResponse().getContentAsString(), "$.data.secret");
        String elevated = JsonPath.read(mvc.perform(authed(post("/api/v1/auth/mfa/enable"), session.token())
                        .cookie(session.refresh()).content("{\"code\":\"" + currentCode(secret) + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.accessToken");

        Tenant elevatedTenant = new Tenant(elevated, tenant.orgId(), tenant.clinicId());
        mvc.perform(scoped(put("/api/v1/organizations/" + tenant.orgId() + "/settings"), elevatedTenant)
                        .content("{\"requireMfa\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.requireMfa").value(true));

        // The pre-MFA access token (still unexpired) is now refused for this workspace.
        mvc.perform(scoped(get("/api/v1/tenancy/context"), tenant))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MFA_REQUIRED"));
        mvc.perform(scoped(get("/api/v1/tenancy/context"), elevatedTenant))
                .andExpect(status().isOk());
    }
}
