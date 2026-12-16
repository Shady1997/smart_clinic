package com.smartclinic.platform;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class FeatureFlags {
    public record FlagInput(String key, String description, Boolean enabled, Integer rolloutPercent, List<String> enabledOrganizations, List<String> disabledOrganizations) {}

    /** Flags the app knows about, created switched on the first time they are read. */
    public static final Map<String, String> KNOWN = Map.of(
            "clinic-intelligence", "No-show risk, demand by hour, utilisation and retention",
            "fhir-api", "FHIR R4 API and API keys for other systems",
            "dicom-viewer", "DICOM image viewer (needs Orthanc on the server)",
            "knowledge-base", "Clinic knowledge base and FAQ on the clinic website",
            "support-tickets", "Help & support tickets to the Smart Clinic team");
    static final Duration CACHE = Duration.ofSeconds(30);

    private final MongoTemplate mongo;
    private final AuditService audit;
    private volatile List<FeatureFlag> cached;
    private volatile Instant cachedAt = Instant.EPOCH;

    public FeatureFlags(MongoTemplate mongo, AuditService audit) {
        this.mongo = mongo;
        this.audit = audit;
    }

    public boolean isOn(String key, String organizationId) {
        return all().stream().filter(f -> f.getKey().equals(key)).findFirst().map(f -> evaluate(f, organizationId)).orElse(KNOWN.containsKey(key));
    }

    public Map<String, Boolean> forOrganization(String organizationId) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        KNOWN.keySet().forEach(k -> out.put(k, true));
        for (FeatureFlag f : all()) out.put(f.getKey(), evaluate(f, organizationId));
        return out;
    }

    static boolean evaluate(FeatureFlag f, String org) {
        if (org != null && f.getDisabledOrganizations().contains(org)) return false;
        if (org != null && f.getEnabledOrganizations().contains(org)) return true;
        if (!f.isEnabled()) return false;
        if (f.getRolloutPercent() >= 100) return true;
        if (org == null || f.getRolloutPercent() <= 0) return false;
        return bucket(f.getKey() + ":" + org) < f.getRolloutPercent();
    }

    /** 0–99, the same for the same flag and organization every time. */
    static int bucket(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return (((h[0] & 0xff) << 8) | (h[1] & 0xff)) % 100;
        } catch (Exception e) {
            return 0;
        }
    }

    public List<FeatureFlag> list() {
        List<FeatureFlag> flags = new ArrayList<>(mongo.findAll(FeatureFlag.class));
        for (var k : KNOWN.entrySet()) {
            if (flags.stream().noneMatch(f -> f.getKey().equals(k.getKey()))) {
                var f = new FeatureFlag();
                f.setKey(k.getKey());
                f.setDescription(k.getValue());
                f.setEnabled(true);
                flags.add(f);
            }
        }
        flags.sort((a, b) -> a.getKey().compareTo(b.getKey()));
        return flags;
    }

    public FeatureFlag save(FlagInput in) {
        if (in == null || in.key() == null || !in.key().matches("^[a-z0-9][a-z0-9-]{1,48}$")) throw invalid("Use a key like new-calendar (lowercase letters, numbers, dashes).");
        FeatureFlag f = mongo.findOne(new Query(Criteria.where("key").is(in.key())), FeatureFlag.class);
        if (f == null) {
            f = new FeatureFlag();
            f.setKey(in.key());
        }
        if (in.description() != null) f.setDescription(in.description().strip());
        if (in.enabled() != null) f.setEnabled(in.enabled());
        if (in.rolloutPercent() != null) {
            if (in.rolloutPercent() < 0 || in.rolloutPercent() > 100) throw invalid("The share must be from 0 to 100 %.");
            f.setRolloutPercent(in.rolloutPercent());
        }
        if (in.enabledOrganizations() != null) f.setEnabledOrganizations(clean(in.enabledOrganizations()));
        if (in.disabledOrganizations() != null) f.setDisabledOrganizations(clean(in.disabledOrganizations()));
        f = mongo.save(f);
        cachedAt = Instant.EPOCH;
        audit.record("FEATURE_FLAG_SAVED", "FeatureFlag", f.getKey(), AuditOutcome.SUCCESS,
                Map.of("enabled", String.valueOf(f.isEnabled()), "rollout", String.valueOf(f.getRolloutPercent())));
        return f;
    }

    private List<FeatureFlag> all() {
        if (cached == null || cachedAt.plus(CACHE).isBefore(Instant.now())) {
            cached = mongo.find(new Query().with(Sort.by("key")), FeatureFlag.class);
            cachedAt = Instant.now();
        }
        return cached;
    }

    private static List<String> clean(List<String> ids) {
        return ids.stream().filter(s -> s != null && !s.isBlank()).map(String::strip).distinct().limit(500).toList();
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
