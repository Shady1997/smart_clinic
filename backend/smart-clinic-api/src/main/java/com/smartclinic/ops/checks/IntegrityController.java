package com.smartclinic.ops.checks;

import com.smartclinic.admin.AdminGuard;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.audit.chain.AuditChainService;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/** Platform admin: is the audit log intact, and did the last backup restore test pass? */
@RestController
@RequestMapping("/api/v1/admin/integrity")
public class IntegrityController {
    /** Backups run daily; a restore test older than this means the test (or the backup) stopped running. */
    static final Duration RESTORE_TEST_MAX_AGE = Duration.ofHours(36);

    public record RestoreStatus(OpsCheck last, boolean stale) {}
    public record Status(AuditChainService.Report audit, RestoreStatus restoreTest) {}

    private final AdminGuard guard;
    private final AuditChainService chain;
    private final MongoTemplate mongo;
    private final AuditService audit;

    public IntegrityController(AdminGuard guard, AuditChainService chain, MongoTemplate mongo, AuditService audit) {
        this.guard = guard;
        this.chain = chain;
        this.mongo = mongo;
        this.audit = audit;
    }

    @GetMapping
    public ApiResponse<Status> status() {
        guard.require();
        return ApiResponse.ok(new Status(chain.lastReport().orElse(null), restore()));
    }

    @PostMapping("/verify-audit")
    public ApiResponse<AuditChainService.Report> verify() {
        guard.require();
        chain.seal(Instant.now().minus(Duration.ofDays(7)));
        var r = chain.verify();
        audit.record("AUDIT_CHAIN_VERIFIED", "AUDIT_CHAIN", null, r.intact() ? AuditOutcome.SUCCESS : AuditOutcome.FAILURE,
                Map.of("links", r.linksChecked(), "problems", r.problems().size()));
        return ApiResponse.ok(r);
    }

    private RestoreStatus restore() {
        OpsCheck last = mongo.findOne(new Query(Criteria.where("type").is("RESTORE_TEST")).with(Sort.by(Sort.Direction.DESC, "at")).limit(1), OpsCheck.class);
        boolean stale = last == null || last.getAt() == null || last.getAt().isBefore(Instant.now().minus(RESTORE_TEST_MAX_AGE));
        return new RestoreStatus(last, stale);
    }
}
