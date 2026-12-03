package com.smartclinic.billing;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

/**
 * What an organization may do under its subscription. Expired organizations keep read access to
 * everything (medical records must stay available) but can't start new paid features.
 * Organizations created before subscriptions existed get a trial on first access.
 */
@Service
public class Entitlements {
    public enum Limit { CLINICS, DOCTORS, STAFF }

    private final SubscriptionRepository subscriptions;
    private final PlanCatalog catalog;
    private final MongoTemplate mongo;
    private final org.springframework.beans.factory.ObjectProvider<SubscriptionService> service;

    public Entitlements(SubscriptionRepository subscriptions, PlanCatalog catalog, MongoTemplate mongo,
                        org.springframework.beans.factory.ObjectProvider<SubscriptionService> service) {
        this.subscriptions = subscriptions;
        this.catalog = catalog;
        this.mongo = mongo;
        this.service = service;
    }

    public Subscription subscription(String orgId) {
        return subscriptions.findById(orgId).orElseGet(() -> service.getObject().startTrial(orgId));
    }

    /** The plan whose limits apply now, or empty when expired. */
    public Optional<PlanCatalog.Plan> plan(String orgId) {
        var s = subscription(orgId);
        if (s.getStatus() == Subscription.Status.EXPIRED) return Optional.empty();
        return catalog.find(s.getPlanCode());
    }

    public boolean writable(String orgId) {
        return subscription(orgId).getStatus() != Subscription.Status.EXPIRED;
    }

    public void requireFeature(String orgId, PlanCatalog.Feature feature) {
        var p = plan(orgId).orElseThrow(Entitlements::expired);
        if (!p.features().contains(feature)) {
            throw new BusinessException(ErrorCode.PLAN_FEATURE_UNAVAILABLE, "Your plan doesn't include this feature.", Map.of("feature", feature.name()));
        }
    }

    public boolean hasFeature(String orgId, PlanCatalog.Feature feature) {
        return plan(orgId).map(p -> p.features().contains(feature)).orElse(false);
    }

    public void requireBelow(String orgId, Limit limit, long current) {
        var p = plan(orgId).orElseThrow(Entitlements::expired);
        int max = switch (limit) {
            case CLINICS -> p.limits().clinics();
            case DOCTORS -> p.limits().doctors();
            case STAFF -> p.limits().staff();
        };
        if (current >= max) {
            throw new BusinessException(ErrorCode.PLAN_LIMIT_REACHED, "Your plan allows up to " + max + " " + limit.name().toLowerCase() + ". Upgrade to add more.",
                    Map.of("limit", limit.name(), "max", max));
        }
    }

    /** Counts one AI request against the monthly quota; refuses when the quota is used up. */
    public void consumeAi(String orgId) {
        var p = plan(orgId).orElseThrow(Entitlements::expired);
        if (!p.features().contains(PlanCatalog.Feature.AI)) {
            throw new BusinessException(ErrorCode.PLAN_FEATURE_UNAVAILABLE, "Your plan doesn't include AI assistance.", Map.of("feature", "AI"));
        }
        String key = orgId + ":" + YearMonth.now(ZoneOffset.UTC);
        var after = mongo.findAndModify(new Query(Criteria.where("_id").is(key)), new Update().inc("count", 1).setOnInsert("organizationId", orgId),
                FindAndModifyOptions.options().upsert(true).returnNew(true), Map.class, "ai_usage");
        long used = after == null ? 1 : ((Number) after.get("count")).longValue();
        if (used > p.limits().aiRequestsPerMonth()) {
            mongo.updateFirst(new Query(Criteria.where("_id").is(key)), new Update().inc("count", -1), "ai_usage");
            throw new BusinessException(ErrorCode.AI_QUOTA_EXCEEDED, "This month's AI requests for your plan are used up.",
                    Map.of("limit", p.limits().aiRequestsPerMonth()));
        }
    }

    public long aiUsedThisMonth(String orgId) {
        var doc = mongo.findById(orgId + ":" + YearMonth.now(ZoneOffset.UTC), Map.class, "ai_usage");
        return doc == null ? 0 : ((Number) doc.get("count")).longValue();
    }

    private static BusinessException expired() {
        return new BusinessException(ErrorCode.SUBSCRIPTION_REQUIRED, "Your subscription has expired. Renew it to continue.");
    }
}
