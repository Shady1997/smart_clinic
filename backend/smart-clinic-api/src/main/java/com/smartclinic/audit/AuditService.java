package com.smartclinic.audit;

import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.web.ClientInfo;
import com.smartclinic.common.web.RequestIdFilter;
import com.smartclinic.identity.service.AuthUser;
import com.smartclinic.identity.service.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final MongoTemplate mongo;

    public AuditService(MongoTemplate mongo) { this.mongo = mongo; }

    /** Records an event attributed to the current user and tenant context. */
    public void record(String action, String resourceType, String resourceId, AuditOutcome outcome,
                       Map<String, Object> details) {
        recordAs(CurrentUser.find().map(AuthUser::userId).orElse(null), action, resourceType, resourceId, outcome, details);
    }

    public void recordAs(String actorId, String action, String resourceType, String resourceId,
                         AuditOutcome outcome, Map<String, Object> details) {
        var ctx = TenantContexts.find();
        recordScoped(actorId, ctx.map(c -> c.organizationId()).orElse(null),
                ctx.map(c -> c.clinicId()).orElse(null), action, resourceType, resourceId, outcome, details);
    }

    public void recordScoped(String actorId, String organizationId, String clinicId, String action,
                             String resourceType, String resourceId, AuditOutcome outcome,
                             Map<String, Object> details) {
        var e = new AuditEvent();
        e.setOccurredAt(Instant.now());
        e.setActorId(actorId);
        e.setOrganizationId(organizationId);
        e.setClinicId(clinicId);
        e.setAction(action);
        e.setResourceType(resourceType);
        e.setResourceId(resourceId);
        e.setOutcome(outcome);
        e.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        e.setIpAddress(ClientInfo.ip());
        e.setDetails(details);
        try {
            mongo.insert(e);
        } catch (RuntimeException ex) {
            // Audit failure must be visible to operations. For regulated actions, consider failing closed instead.
            log.error("AUDIT_WRITE_FAILED action={} resourceType={} resourceId={}", action, resourceType, resourceId, ex);
        }
    }

    public List<AuditEvent> listForOrganization(String organizationId, int page, int size) {
        var q = new Query(Criteria.where("organizationId").is(organizationId))
                .with(Sort.by(Sort.Direction.DESC, "occurredAt"))
                .skip((long) page * size).limit(size);
        return mongo.find(q, AuditEvent.class);
    }
}
