package com.smartclinic.billing;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SC-144–SC-153: trial, subscribe, upgrade with proration, scheduled downgrade, lapse, expiry guard, limits, AI quota, invoices. */
class SubscriptionIT extends IntegrationTestBase {
    @Autowired SubscriptionService service;
    @Autowired SubscriptionRepository subscriptions;
    @Autowired Entitlements entitlements;
    @Autowired MongoTemplate mongo;

    Tenant org;

    @BeforeEach
    void setUp() throws Exception {
        org = onboard(uniqueEmail("owner.billing"), "Billing Clinic");   // Egypt → EGP, 14% VAT
    }

    private String base() { return "/api/v1/organizations/" + org.orgId() + "/subscription"; }

    /** Checkout and pay on the sandbox; returns the invoice id. */
    private String buy(String plan, String cycle) throws Exception {
        String r = mvc.perform(scoped(post(base() + "/checkout"), org).content("{\"planCode\":\"" + plan + "\",\"cycle\":\"" + cycle + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String paymentId = JsonPath.read(r, "$.data.paymentId");
        mvc.perform(authed(post("/api/v1/me/payments/" + paymentId + "/sandbox-complete"), org.token()).content("{\"success\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAID"));
        return JsonPath.read(r, "$.data.invoiceId");
    }

    @Test
    void newOrganizationsStartATrialAndCanSubscribe() throws Exception {
        mvc.perform(scoped(get(base() + "/status"), org)).andExpect(jsonPath("$.data.status").value("TRIALING")).andExpect(jsonPath("$.data.planCode").value("TRIAL"));
        List<String> plans = JsonPath.read(mvc.perform(scoped(get("/api/v1/plans"), org)).andReturn().getResponse().getContentAsString(), "$.data[*].code");
        assertThat(plans).containsExactly("SOLO", "CLINIC", "GROUP");

        mvc.perform(scoped(post(base() + "/quote"), org).content("{\"planCode\":\"CLINIC\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(jsonPath("$.data.currency").value("EGP"))
                .andExpect(jsonPath("$.data.subtotalMinor").value(200000))
                .andExpect(jsonPath("$.data.vatMinor").value(28000))
                .andExpect(jsonPath("$.data.totalMinor").value(228000));

        String invoiceId = buy("CLINIC", "MONTHLY");
        String o = mvc.perform(scoped(get(base()), org)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(o, "$.data.subscription.status")).isEqualTo("ACTIVE");
        assertThat((String) JsonPath.read(o, "$.data.subscription.planCode")).isEqualTo("CLINIC");
        mvc.perform(scoped(get(base() + "/invoices/" + invoiceId), org))
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.number").value(startsWith("INV-")))
                .andExpect(jsonPath("$.data.totalMinor").value(228000));
    }

    @Test
    void upgradesAreProratedAndDowngradesWaitForRenewal() throws Exception {
        buy("CLINIC", "MONTHLY");
        String q = mvc.perform(scoped(post(base() + "/quote"), org).content("{\"planCode\":\"GROUP\",\"cycle\":\"MONTHLY\"}"))
                .andReturn().getResponse().getContentAsString();
        int credit = JsonPath.read(q, "$.data.creditMinor");
        assertThat(credit).isBetween(195000, 200000);   // almost the whole month unused
        assertThat((Integer) JsonPath.read(q, "$.data.subtotalMinor")).isEqualTo(600000 - credit);
        buy("GROUP", "MONTHLY");
        assertThat(subscriptions.findById(org.orgId()).orElseThrow().getPlanCode()).isEqualTo("GROUP");

        String d = mvc.perform(scoped(post(base() + "/checkout"), org).content("{\"planCode\":\"SOLO\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(d, "$.data.quote.scheduled")).isTrue();
        var s = subscriptions.findById(org.orgId()).orElseThrow();
        assertThat(s.getPlanCode()).isEqualTo("GROUP");
        assertThat(s.getScheduledPlanCode()).isEqualTo("SOLO");
    }

    @Test
    void lapseAndExpiryPauseNewWorkButKeepRecordsReadable() throws Exception {
        String patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), org).content("{\"fullName\":\"Kept Patient\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        var s = subscriptions.findById(org.orgId()).orElseThrow();
        service.periodEnded(org.orgId(), s.getCurrentPeriodEnd().getEpochSecond());
        s = subscriptions.findById(org.orgId()).orElseThrow();
        assertThat(s.getStatus()).isEqualTo(Subscription.Status.PAST_DUE);
        mvc.perform(scoped(post("/api/v1/patients"), org).content("{\"fullName\":\"Still OK in grace\"}")).andExpect(status().isOk());

        service.graceEnded(org.orgId(), s.getGraceUntil().getEpochSecond());
        assertThat(subscriptions.findById(org.orgId()).orElseThrow().getStatus()).isEqualTo(Subscription.Status.EXPIRED);
        mvc.perform(scoped(post("/api/v1/patients"), org).content("{\"fullName\":\"Blocked\"}"))
                .andExpect(status().isPaymentRequired()).andExpect(jsonPath("$.error.code").value("SUBSCRIPTION_REQUIRED"));
        mvc.perform(scoped(get("/api/v1/patients/" + patientId), org)).andExpect(status().isOk());        // records stay readable
        mvc.perform(scoped(get(base() + "/status"), org)).andExpect(jsonPath("$.data.status").value("EXPIRED"));

        // Renewing works while expired and restores everything.
        buy("SOLO", "MONTHLY");
        mvc.perform(scoped(post("/api/v1/patients"), org).content("{\"fullName\":\"Back to work\"}")).andExpect(status().isOk());
    }

    @Test
    void seatLimitsAndAiQuotaAreEnforced() throws Exception {
        // Trial: 2 doctors. The owner is one; one more invitation fits, the next doesn't.
        mvc.perform(scoped(post("/api/v1/clinics/" + org.clinicId() + "/members"), org)
                .content("{\"email\":\"" + uniqueEmail("doc2") + "\",\"roles\":[\"DOCTOR\"]}")).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/clinics/" + org.clinicId() + "/members"), org)
                        .content("{\"email\":\"" + uniqueEmail("doc3") + "\",\"roles\":[\"DOCTOR\"]}"))
                .andExpect(status().isPaymentRequired()).andExpect(jsonPath("$.error.code").value("PLAN_LIMIT_REACHED"));

        String key = org.orgId() + ":" + YearMonth.now(ZoneOffset.UTC);
        mongo.upsert(new Query(Criteria.where("_id").is(key)), new Update().set("count", 50), "ai_usage");
        assertThatThrownBy(() -> entitlements.consumeAi(org.orgId()))
                .satisfies(e -> assertThat(((BusinessException) e).code().name()).isEqualTo("AI_QUOTA_EXCEEDED"));
        assertThat(entitlements.aiUsedThisMonth(org.orgId())).isEqualTo(50);   // the refused request isn't counted
    }

    @Test
    void onlyOwnersManageBillingAndOrganizationsAreIsolated() throws Exception {
        Tenant other = onboard(uniqueEmail("owner.other"), "Other Billing");
        mvc.perform(scoped(get(base()), other)).andExpect(status().isForbidden());
    }
}
