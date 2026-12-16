package com.smartclinic.integrations;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ApiKeyService {
    public record KeyInput(String name, List<String> scopes, List<String> allowedIps, Integer expiresInDays, Integer perMinute) {}
    /** Returned once: the only time the full key is visible. */
    public record Created(ApiKey key, String secret) {}

    static final String PREFIX = "sck_";

    private final MongoTemplate mongo;
    private final OrganizationRepository orgs;
    private final ClinicalAccess names;
    private final AuditService audit;

    public ApiKeyService(MongoTemplate mongo, OrganizationRepository orgs, ClinicalAccess names, AuditService audit) {
        this.mongo = mongo;
        this.orgs = orgs;
        this.names = names;
        this.audit = audit;
    }

    public List<ApiKey> list(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId())).with(Sort.by(Sort.Direction.DESC, "createdAt")), ApiKey.class);
    }

    public Created create(TenantContext ctx, KeyInput in) {
        String name = in == null || in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 80) throw invalid("Give the key a name (up to 80 characters), e.g. the system that will use it.");
        List<String> scopes = in.scopes() == null ? List.of() : in.scopes().stream().distinct().toList();
        if (scopes.isEmpty() || !Scopes.ALL.containsAll(scopes)) throw invalid("Choose what the key may do.");
        List<String> ips = new ArrayList<>();
        if (in.allowedIps() != null) for (String ip : in.allowedIps()) {
            String s = ip == null ? "" : ip.strip();
            if (s.isEmpty()) continue;
            if (!s.matches("^[0-9a-fA-F:.]{3,45}$")) throw invalid("Enter IP addresses like 203.0.113.10.");
            ips.add(s);
        }
        int perMinute = in.perMinute() == null ? 600 : in.perMinute();
        if (perMinute < 10 || perMinute > 6000) throw invalid("The limit must be between 10 and 6000 requests a minute.");
        Integer days = in.expiresInDays();
        if (days != null && (days < 1 || days > 730)) throw invalid("A key can last from 1 to 730 days.");

        String secret = PREFIX + Tokens.newToken().replaceAll("[^A-Za-z0-9]", "");
        var k = new ApiKey();
        k.setOrganizationId(ctx.organizationId());
        k.setClinicId(ctx.clinicId());
        k.setName(name);
        k.setPrefix(secret.substring(0, 12));
        k.setKeyHash(Tokens.sha256(secret));
        k.setScopes(new ArrayList<>(scopes));
        k.setAllowedIps(ips);
        k.setPerMinute(perMinute);
        k.setExpiresAt(days == null ? null : Instant.now().plus(Duration.ofDays(days)));
        k.setCreatedByName(names.displayName(ctx.userId()));
        k = mongo.save(k);
        audit.record("API_KEY_CREATED", "ApiKey", k.getId(), AuditOutcome.SUCCESS, Map.of("scopes", String.join(",", scopes)));
        return new Created(k, secret);
    }

    public ApiKey revoke(TenantContext ctx, String id) {
        var k = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), ApiKey.class);
        if (k == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This key was not found.");
        if (k.getRevokedAt() == null) {
            k.setRevokedAt(Instant.now());
            k.setRevokedBy(ctx.userId());
            k = mongo.save(k);
            audit.record("API_KEY_REVOKED", "ApiKey", id, AuditOutcome.SUCCESS, Map.of());
        }
        return k;
    }

    /** Finds a usable key for the secret sent by a caller. */
    public Optional<IntegrationContext> authenticate(String secret, String ip) {
        if (secret == null || !secret.startsWith(PREFIX) || secret.length() > 200) return Optional.empty();
        var k = mongo.findOne(new Query(Criteria.where("keyHash").is(Tokens.sha256(secret))), ApiKey.class);
        if (k == null || k.getRevokedAt() != null || (k.getExpiresAt() != null && k.getExpiresAt().isBefore(Instant.now()))) return Optional.empty();
        if (!k.getAllowedIps().isEmpty() && !k.getAllowedIps().contains(ip)) return Optional.empty();
        if (k.getLastUsedAt() == null || k.getLastUsedAt().isBefore(Instant.now().minusSeconds(60))) {
            mongo.updateFirst(new Query(Criteria.where("_id").is(k.getId())), new Update().set("lastUsedAt", Instant.now()).set("lastUsedIp", ip), ApiKey.class);
        }
        String country = orgs.findById(k.getOrganizationId()).map(o -> o.getCountryCode()).orElse(null);
        return Optional.of(new IntegrationContext(k.getId(), k.getName(), k.getOrganizationId(), k.getClinicId(), country, List.copyOf(k.getScopes())));
    }

    public int perMinute(String keyId) {
        var k = mongo.findById(keyId, ApiKey.class);
        return k == null ? 600 : k.getPerMinute();
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
