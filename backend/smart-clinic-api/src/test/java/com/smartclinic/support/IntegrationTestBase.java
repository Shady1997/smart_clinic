package com.smartclinic.support;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Shared containers (started once per JVM) and helpers for API-level integration tests. */
@SpringBootTest
@org.springframework.context.annotation.Import(TestMailbox.Config.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestBase {
    /**
     * MongoDB as a single-node replica set (transactions need one). Testcontainers 2's MongoDBContainer no longer
     * sets this up by itself, so it's done here exactly like infrastructure/mongo/init-replica-set.sh does for Docker.
     */
    static final GenericContainer<?> MONGO = new GenericContainer<>("mongo:7.0")
            .withCommand("--replSet", "rs0", "--bind_ip_all")
            .withExposedPorts(27017)
            .waitingFor(Wait.forLogMessage("(?is).*waiting for connections.*", 1));
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    private static final AtomicInteger SEQ = new AtomicInteger();

    static {
        MONGO.start();
        initiateReplicaSet();
        REDIS.start();
    }

    /** directConnection: talk to this one node (its replica-set name for itself is "localhost", unreachable from here). */
    static String mongoUri() {
        return "mongodb://" + MONGO.getHost() + ":" + MONGO.getMappedPort(27017) + "/smart_clinic_test?directConnection=true";
    }

    private static void initiateReplicaSet() {
        try {
            MONGO.execInContainer("mongosh", "--quiet", "--eval",
                    "try { rs.status().ok } catch (e) { rs.initiate({_id: 'rs0', members: [{_id: 0, host: 'localhost:27017'}]}).ok }");
            for (int i = 0; i < 120; i++) {   // up to 60 s for the node to become primary
                var r = MONGO.execInContainer("mongosh", "--quiet", "--eval", "db.hello().isWritablePrimary");
                if (r.getStdout().trim().endsWith("true")) return;
                Thread.sleep(500);
            }
            throw new IllegalStateException("MongoDB test replica set did not become primary");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not set up the MongoDB test replica set", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.mongodb.uri", IntegrationTestBase::mongoUri);        // Spring Boot 4
        r.add("spring.data.mongodb.uri", IntegrationTestBase::mongoUri);
        r.add("spring.data.redis.host", REDIS::getHost);
        r.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        // Background schedules that tests drive themselves (no timing surprises in the middle of a test).
        r.add("app.audit.seal-initial-delay", () -> "PT24H");
        r.add("app.audit.catch-up-cron", () -> "-");
        r.add("app.audit.verify-cron", () -> "-");
        r.add("app.automation.scan-cron", () -> "-");
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected tools.jackson.databind.ObjectMapper mapper;

    protected static final String PASSWORD = "correct-horse-battery";

    public record Session(String token, Cookie refresh) {}
    public record Tenant(String token, String orgId, String clinicId) {}

    protected static String uniqueEmail(String prefix) {
        return prefix + "." + SEQ.incrementAndGet() + "." + System.nanoTime() + "@example.com";
    }

    protected void register(String email, String userType) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s","displayName":"Test User","userType":"%s"}
                """.formatted(email, PASSWORD, userType))).andExpect(status().isOk());
    }

    protected MvcResult loginRaw(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s"}
                """.formatted(email, PASSWORD))).andExpect(status().isOk()).andReturn();
    }

    protected Session login(String email) throws Exception {
        MvcResult r = loginRaw(email);
        return new Session(JsonPath.read(r.getResponse().getContentAsString(), "$.data.accessToken"),
                r.getResponse().getCookie("sc_refresh"));
    }

    protected Tenant onboard(String email, String clinicName) throws Exception {
        register(email, "DOCTOR");
        String token = login(email).token();
        return createOrganization(token, clinicName);
    }

    protected Tenant createOrganization(String token, String clinicName) throws Exception {
        String org = mvc.perform(post("/api/v1/organizations").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"%s Practice","type":"INDIVIDUAL","countryCode":"EG","firstClinic":{"name":"%s"}}
                        """.formatted(clinicName, clinicName))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Tenant(token, JsonPath.read(org, "$.data.organization.id"),
                JsonPath.read(org, "$.data.clinics[0].clinic.id"));
    }

    protected static MockHttpServletRequestBuilder scoped(MockHttpServletRequestBuilder b, Tenant t) {
        return b.header("Authorization", "Bearer " + t.token())
                .header("X-Organization-Id", t.orgId())
                .header("X-Clinic-Id", t.clinicId())
                .contentType(MediaType.APPLICATION_JSON);
    }

    protected static MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }
}
