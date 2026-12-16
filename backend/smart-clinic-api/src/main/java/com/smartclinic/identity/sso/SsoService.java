package com.smartclinic.identity.sso;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.domain.PlatformUser;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.identity.service.AuthService;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.OrganizationMembershipRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.LocatorAdapter;
import io.jsonwebtoken.security.Jwks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * OpenID Connect sign-in (authorization code + PKCE) with each organization's own identity provider. Only existing
 * staff of that organization can sign in this way; the ID token's signature, issuer, audience, expiry and nonce are
 * checked, and the email must be verified by the provider.
 */
@Service
public class SsoService {
    public record ConfigInput(Boolean enabled, String issuer, String clientId, String clientSecret, List<String> emailDomains,
                              Boolean trustIdpMfa, Boolean requireSso, String buttonLabel) {}
    public record Lookup(boolean available, String organizationName, String buttonLabel) {}
    public record Started(String redirectUrl, String browserCookie) {}
    public record Finished(AuthService.TokenPair tokens) {}
    record Provider(String authorizationEndpoint, String tokenEndpoint, String jwksUri, String issuer) {}

    static final Duration STATE_TTL = Duration.ofMinutes(10);

    private final MongoTemplate mongo;
    private final FieldEncryptor crypto;
    private final AuthService auth;
    private final PlatformUserRepository users;
    private final OrganizationRepository orgs;
    private final OrganizationMembershipRepository orgMembers;
    private final ClinicMembershipRepository clinicMembers;
    private final ObjectMapper mapper;
    private final AuditService audit;
    private final String baseUrl;
    private final boolean allowHttp;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final Map<String, Provider> providers = new java.util.concurrent.ConcurrentHashMap<>();

    public SsoService(MongoTemplate mongo, FieldEncryptor crypto, AuthService auth, PlatformUserRepository users, OrganizationRepository orgs,
                      OrganizationMembershipRepository orgMembers, ClinicMembershipRepository clinicMembers, ObjectMapper mapper, AuditService audit,
                      AppProperties props, @Value("${app.sso.allow-http:false}") boolean allowHttp) {
        this.mongo = mongo;
        this.crypto = crypto;
        this.auth = auth;
        this.users = users;
        this.orgs = orgs;
        this.orgMembers = orgMembers;
        this.clinicMembers = clinicMembers;
        this.mapper = mapper;
        this.audit = audit;
        this.baseUrl = props.web() == null || props.web().baseUrl() == null ? "" : props.web().baseUrl().replaceAll("/+$", "");
        this.allowHttp = allowHttp;
    }

    // ── Organization settings ──

    public SsoConfig config(TenantContext ctx) {
        SsoConfig c = mongo.findOne(new Query(Criteria.where("organizationId").is(ctx.organizationId())), SsoConfig.class);
        if (c != null) return c;
        c = new SsoConfig();
        c.setOrganizationId(ctx.organizationId());
        return c;
    }

    public SsoConfig save(TenantContext ctx, ConfigInput in) {
        SsoConfig c = config(ctx);
        if (in.issuer() != null) {
            String iss = in.issuer().strip().replaceAll("/+$", "");
            if (!iss.isEmpty() && !iss.startsWith("https://") && !(allowHttp && iss.startsWith("http://"))) throw invalid("The issuer must be an https address.");
            c.setIssuer(iss.isEmpty() ? null : iss);
            providers.remove(c.getOrganizationId());
        }
        if (in.clientId() != null) c.setClientId(in.clientId().strip().isEmpty() ? null : in.clientId().strip());
        if (in.clientSecret() != null && !in.clientSecret().isBlank()) c.setClientSecretEncrypted(crypto.encrypt(in.clientSecret().strip()));
        if (in.emailDomains() != null) {
            List<String> d = new ArrayList<>();
            for (String s : in.emailDomains()) {
                String x = s == null ? "" : s.strip().toLowerCase(Locale.ROOT).replaceFirst("^@", "");
                if (x.isEmpty()) continue;
                if (!x.matches("^[a-z0-9.-]+\\.[a-z]{2,}$")) throw invalid("Enter email domains like myclinic.com.");
                SsoConfig other = mongo.findOne(new Query(Criteria.where("emailDomains").is(x).and("organizationId").ne(c.getOrganizationId())), SsoConfig.class);
                if (other != null) throw invalid("The domain " + x + " is already used by another organization.");
                d.add(x);
            }
            c.setEmailDomains(d);
        }
        if (in.trustIdpMfa() != null) c.setTrustIdpMfa(in.trustIdpMfa());
        if (in.buttonLabel() != null) c.setButtonLabel(in.buttonLabel().isBlank() ? null : in.buttonLabel().strip().substring(0, Math.min(60, in.buttonLabel().strip().length())));
        if (in.enabled() != null) c.setEnabled(in.enabled());
        if (in.requireSso() != null) c.setRequireSso(in.requireSso());
        if (c.isEnabled() && (c.getIssuer() == null || c.getClientId() == null || !c.hasSecret() || c.getEmailDomains().isEmpty())) {
            throw invalid("Fill in the issuer, client ID, client secret and at least one email domain before switching single sign-on on.");
        }
        if (c.isRequireSso() && !c.isEnabled()) throw invalid("Switch single sign-on on before making it required.");
        c = mongo.save(c);
        audit.record("SSO_CONFIG_SAVED", "Organization", c.getOrganizationId(), AuditOutcome.SUCCESS,
                Map.of("enabled", String.valueOf(c.isEnabled()), "required", String.valueOf(c.isRequireSso())));
        return c;
    }

    /** Fetches the provider's discovery document to check the settings. */
    public Map<String, String> test(TenantContext ctx) {
        SsoConfig c = config(ctx);
        if (c.getIssuer() == null) throw invalid("Enter the issuer first.");
        providers.remove(c.getOrganizationId());
        Provider p = provider(c);
        return Map.of("authorizationEndpoint", p.authorizationEndpoint(), "tokenEndpoint", p.tokenEndpoint(), "redirectUri", redirectUri());
    }

    public String redirectUri() { return baseUrl + "/api/v1/auth/sso/callback"; }

    // ── Sign-in ──

    public Lookup lookup(String email) {
        return byEmail(email).map(c -> new Lookup(true, orgs.findById(c.getOrganizationId()).map(o -> o.getName()).orElse(null), c.getButtonLabel()))
                .orElse(new Lookup(false, null, null));
    }

    public Started start(String email) {
        SsoConfig c = byEmail(email).orElseThrow(() -> invalid("Single sign-on isn't set up for this email address."));
        Provider p = provider(c);
        String state = Tokens.newToken(), nonce = Tokens.newToken(), verifier = Tokens.newToken() + Tokens.newToken(), browser = Tokens.newToken();
        var s = new SsoState();
        s.setStateHash(Tokens.sha256(state));
        s.setOrganizationId(c.getOrganizationId());
        s.setNonce(nonce);
        s.setCodeVerifier(verifier);
        s.setBrowserHash(Tokens.sha256(browser));
        s.setExpiresAt(Instant.now().plus(STATE_TTL));
        mongo.insert(s);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier.getBytes(StandardCharsets.US_ASCII)));
        String url = p.authorizationEndpoint() + (p.authorizationEndpoint().contains("?") ? "&" : "?")
                + "response_type=code&scope=" + enc("openid email profile") + "&client_id=" + enc(c.getClientId())
                + "&redirect_uri=" + enc(redirectUri()) + "&state=" + enc(state) + "&nonce=" + enc(nonce)
                + "&code_challenge=" + enc(challenge) + "&code_challenge_method=S256"
                + (email == null || email.isBlank() ? "" : "&login_hint=" + enc(email.strip()));
        return new Started(url, browser);
    }

    public Finished finish(String code, String state, String browserCookie, String userAgent) {
        if (code == null || state == null) throw invalid("Sign-in was cancelled.");
        SsoState s = mongo.findAndRemove(new Query(Criteria.where("_id").is(Tokens.sha256(state))), SsoState.class);
        if (s == null || s.getExpiresAt().isBefore(Instant.now())) throw invalid("This sign-in link has expired. Start again.");
        if (browserCookie == null || !MessageDigest.isEqual(Tokens.sha256(browserCookie).getBytes(StandardCharsets.UTF_8), s.getBrowserHash().getBytes(StandardCharsets.UTF_8))) {
            throw invalid("Start the sign-in again from this browser.");
        }
        SsoConfig c = mongo.findOne(new Query(Criteria.where("organizationId").is(s.getOrganizationId()).and("enabled").is(true)), SsoConfig.class);
        if (c == null) throw invalid("Single sign-on is switched off for this organization.");
        Provider p = provider(c);

        String form = "grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(redirectUri()) + "&client_id=" + enc(c.getClientId())
                + "&client_secret=" + enc(crypto.decrypt(c.getClientSecretEncrypted())) + "&code_verifier=" + enc(s.getCodeVerifier());
        JsonNode token = json(HttpRequest.newBuilder(URI.create(p.tokenEndpoint())).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build());
        String idToken = token.path("id_token").asString();
        if (idToken == null || idToken.isBlank()) throw invalid("The identity provider didn't send an ID token.");
        Claims claims = verify(idToken, p, c.getClientId());
        if (!s.getNonce().equals(claims.get("nonce", String.class))) throw invalid("The sign-in answer didn't match. Start again.");

        String email = claims.get("email", String.class);
        Boolean verified = claims.get("email_verified", Boolean.class);
        if (email == null || !Boolean.TRUE.equals(verified)) throw invalid("Your identity provider must share a verified email address.");
        String em = email.strip().toLowerCase(Locale.ROOT);
        if (c.getEmailDomains().stream().noneMatch(d -> em.endsWith("@" + d))) throw invalid("This email address doesn't belong to the organization's domains.");
        PlatformUser user = users.findByEmail(em).filter(u -> isMember(u.getId(), c.getOrganizationId()))
                .orElseThrow(() -> {
                    audit.recordAs(null, "LOGIN_SSO", "Organization", c.getOrganizationId(), AuditOutcome.DENIED, Map.of("reason", "NOT_A_MEMBER"));
                    return invalid("There is no staff account for " + em + " in this organization. Ask your administrator to invite you.");
                });
        Object amr = claims.get("amr");
        boolean mfa = c.isTrustIdpMfa() || (amr instanceof Collection<?> list && list.stream().anyMatch(x -> List.of("mfa", "otp", "hwk", "swk").contains(String.valueOf(x))));
        return new Finished(auth.completeSsoLogin(user, mfa, userAgent));
    }

    Claims verify(String idToken, Provider p, String clientId) {
        Map<String, Key> keys = new HashMap<>();
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(p.jwksUri())).timeout(Duration.ofSeconds(10)).GET().build());
        for (var jwk : Jwks.setParser().build().parse(r.body()).getKeys()) keys.put(jwk.getId(), jwk.toKey());
        try {
            Claims claims = Jwts.parser().keyLocator(new LocatorAdapter<Key>() {
                        @Override
                        protected Key locate(JwsHeader header) { return keys.get(header.getKeyId()); }
                    }).requireIssuer(p.issuer()).clockSkewSeconds(60).build().parseSignedClaims(idToken).getPayload();
            if (claims.getAudience() == null || !claims.getAudience().contains(clientId)) throw invalid("The sign-in answer was meant for another application.");
            return claims;
        } catch (io.jsonwebtoken.JwtException e) {
            throw invalid("The sign-in answer could not be verified.");
        }
    }

    private Provider provider(SsoConfig c) {
        return providers.computeIfAbsent(c.getOrganizationId(), k -> {
            JsonNode d = json(HttpRequest.newBuilder(URI.create(c.getIssuer() + "/.well-known/openid-configuration")).timeout(Duration.ofSeconds(10)).GET().build());
            String issuer = d.path("issuer").asString();
            if (issuer == null || !issuer.replaceAll("/+$", "").equals(c.getIssuer())) {
                throw invalid("The provider says its issuer is " + issuer + ". Use exactly that address.");
            }
            return new Provider(d.path("authorization_endpoint").asString(), d.path("token_endpoint").asString(), d.path("jwks_uri").asString(), issuer);
        });
    }

    private Optional<SsoConfig> byEmail(String email) {
        if (email == null || !email.contains("@")) return Optional.empty();
        String domain = email.strip().toLowerCase(Locale.ROOT).substring(email.strip().indexOf('@') + 1);
        return Optional.ofNullable(mongo.findOne(new Query(Criteria.where("emailDomains").is(domain).and("enabled").is(true)), SsoConfig.class));
    }

    private boolean isMember(String userId, String orgId) {
        return orgMembers.findByOrganizationIdAndUserIdAndStatus(orgId, userId, MembershipStatus.ACTIVE).isPresent()
                || clinicMembers.findByUserIdAndStatus(userId, MembershipStatus.ACTIVE).stream().anyMatch(m -> orgId.equals(m.getOrganizationId()));
    }

    private JsonNode json(HttpRequest req) {
        HttpResponse<String> r = send(req);
        if (r.statusCode() / 100 != 2) throw invalid("The identity provider answered " + r.statusCode() + ". Check the settings.");
        return mapper.readTree(r.body());
    }

    private HttpResponse<String> send(HttpRequest req) {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw invalid("The identity provider could not be reached.");
        }
    }

    private static byte[] sha256(byte[] b) {
        try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
