package com.smartclinic.prescriptions.sets;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Saved medicine sets of the current clinic. */
@RestController
@RequestMapping("/api/v1/prescription-sets")
public class RxSetController {
    static final int MAX_SETS = 200;
    static final int MAX_ITEMS = 20;

    public record SetInput(String name, List<RxSet.Item> items) {}

    private final RxSetRepository sets;
    private final PlatformUserRepository users;
    private final AuditService audit;

    public RxSetController(RxSetRepository sets, PlatformUserRepository users, AuditService audit) {
        this.sets = sets;
        this.users = users;
        this.audit = audit;
    }

    @GetMapping
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<List<RxSet>> list() {
        return ApiResponse.ok(sets.findByClinicIdOrderByTimesUsedDescNameAsc(TenantContexts.requireClinic().clinicId()));
    }

    @PostMapping
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<RxSet> create(@RequestBody SetInput in) {
        TenantContext ctx = TenantContexts.requireClinic();
        String name = validate(in);
        if (sets.countByClinicId(ctx.clinicId()) >= MAX_SETS) throw invalid("This clinic already has the most saved sets allowed. Delete one first.");
        if (sets.existsByClinicIdAndNameIgnoreCase(ctx.clinicId(), name)) throw invalid("A set with this name already exists.");
        RxSet s = new RxSet();
        s.setOrganizationId(ctx.organizationId());
        s.setClinicId(ctx.clinicId());
        s.setName(name);
        s.setItems(clean(in.items()));
        s.setCreatedBy(ctx.userId());
        s.setCreatedByName(users.findById(ctx.userId()).map(u -> u.getDisplayName()).orElse(null));
        s = sets.save(s);
        audit.record("PRESCRIPTION_SET_CREATED", "PRESCRIPTION_SET", s.getId(), AuditOutcome.SUCCESS, Map.of("name", name));
        return ApiResponse.ok(s);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<RxSet> update(@PathVariable String id, @RequestBody SetInput in) {
        TenantContext ctx = TenantContexts.requireClinic();
        RxSet s = mine(ctx, id);
        String name = validate(in);
        if (!s.getName().equalsIgnoreCase(name) && sets.existsByClinicIdAndNameIgnoreCase(ctx.clinicId(), name)) {
            throw invalid("A set with this name already exists.");
        }
        s.setName(name);
        s.setItems(clean(in.items()));
        audit.record("PRESCRIPTION_SET_UPDATED", "PRESCRIPTION_SET", s.getId(), AuditOutcome.SUCCESS, Map.of("name", name));
        return ApiResponse.ok(sets.save(s));
    }

    /** Counts uses so the most used sets come first. */
    @PostMapping("/{id}/used")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<Void> used(@PathVariable String id) {
        RxSet s = sets.findByIdAndClinicId(id, TenantContexts.requireClinic().clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "Set not found."));
        s.setTimesUsed(s.getTimesUsed() + 1);
        sets.save(s);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.PRESCRIPTION_CREATE)
    public ApiResponse<Void> delete(@PathVariable String id) {
        TenantContext ctx = TenantContexts.requireClinic();
        RxSet s = mine(ctx, id);
        sets.delete(s);
        audit.record("PRESCRIPTION_SET_DELETED", "PRESCRIPTION_SET", id, AuditOutcome.SUCCESS, Map.of("name", s.getName()));
        return ApiResponse.ok(null);
    }

    /** Anyone who prescribes can use a set; only its author or a clinic admin can change it. */
    private RxSet mine(TenantContext ctx, String id) {
        RxSet s = sets.findByIdAndClinicId(id, ctx.clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "Set not found."));
        if (!ctx.userId().equals(s.getCreatedBy()) && !ctx.has(Permission.CLINIC_SETTINGS_UPDATE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only the person who made this set or a clinic admin can change it.");
        }
        return s;
    }

    private static String validate(SetInput in) {
        String name = in == null || in.name() == null ? "" : in.name().trim();
        if (name.isEmpty() || name.length() > 80) throw invalid("Give the set a name of up to 80 characters.");
        if (in.items() == null || in.items().isEmpty()) throw invalid("Add at least one medicine to the set.");
        if (in.items().size() > MAX_ITEMS) throw invalid("A set can have up to 20 medicines.");
        for (var it : in.items()) {
            if (it == null || ((it.getMedicationId() == null || it.getMedicationId().isBlank()) && (it.getLabel() == null || it.getLabel().isBlank()))) {
                throw invalid("Each medicine in the set needs a name.");
            }
        }
        return name;
    }

    private static List<RxSet.Item> clean(List<RxSet.Item> items) {
        return items.stream().peek(i -> {
            i.setLabel(trim(i.getLabel(), 160));
            i.setDose(trim(i.getDose(), 80));
            i.setRoute(trim(i.getRoute(), 40));
            i.setFrequency(trim(i.getFrequency(), 80));
            i.setDuration(trim(i.getDuration(), 80));
            i.setQuantity(trim(i.getQuantity(), 40));
            i.setInstructions(trim(i.getInstructions(), 300));
        }).toList();
    }

    private static String trim(String s, int max) {
        if (s == null) return null;
        s = s.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException invalid(String m) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, m);
    }
}
