package com.smartclinic.inventory;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Clinic stock: items in batches, earliest-expiry-first dispensing, low-stock and expiry warnings, full movement log. */
@Service
public class InventoryService {
    static final int EXPIRY_WARNING_DAYS = 60;

    public record ItemInput(String name, StockItem.Kind kind, String unit, String medicationId, Integer reorderLevel, Long priceMinor) {}
    public record ReceiveInput(int quantity, String batchNo, LocalDate expiry, Long costMinor) {}
    public record ChangeInput(int quantity, String reason, String patientId) {}
    public record ItemView(StockItem item, int available, int expired, boolean low, LocalDate nextExpiry, int expiringSoon) {}
    public record Overview(List<ItemView> items, int lowCount, int expiringCount, int expiredCount) {}

    private final StockItemRepository items;
    private final StockMovementRepository movements;
    private final PlatformUserRepository users;
    private final ClinicRepository clinics;
    private final AuditService audit;

    public InventoryService(StockItemRepository items, StockMovementRepository movements, PlatformUserRepository users,
                            ClinicRepository clinics, AuditService audit) {
        this.items = items;
        this.movements = movements;
        this.users = users;
        this.clinics = clinics;
        this.audit = audit;
    }

    public Overview overview(TenantContext ctx) {
        LocalDate today = today(ctx);
        List<ItemView> list = items.findByClinicIdAndArchivedFalseOrderByNameAsc(ctx.clinicId()).stream().map(i -> view(i, today)).toList();
        return new Overview(list, (int) list.stream().filter(ItemView::low).count(),
                (int) list.stream().filter(v -> v.expiringSoon() > 0).count(), (int) list.stream().filter(v -> v.expired() > 0).count());
    }

    public ItemView create(TenantContext ctx, ItemInput in) {
        String name = name(in);
        if (items.existsByClinicIdAndNameIgnoreCaseAndArchivedFalse(ctx.clinicId(), name)) throw invalid("An item with this name already exists.");
        StockItem i = new StockItem();
        i.setOrganizationId(ctx.organizationId());
        i.setClinicId(ctx.clinicId());
        apply(i, in, name);
        i = items.save(i);
        audit.record("STOCK_ITEM_CREATED", "STOCK_ITEM", i.getId(), AuditOutcome.SUCCESS, Map.of("name", name));
        return view(i, today(ctx));
    }

    public ItemView update(TenantContext ctx, String id, ItemInput in) {
        StockItem i = require(ctx, id);
        String name = name(in);
        if (!i.getName().equalsIgnoreCase(name) && items.existsByClinicIdAndNameIgnoreCaseAndArchivedFalse(ctx.clinicId(), name)) {
            throw invalid("An item with this name already exists.");
        }
        apply(i, in, name);
        return view(items.save(i), today(ctx));
    }

    public void archive(TenantContext ctx, String id) {
        StockItem i = require(ctx, id);
        i.setArchived(true);
        items.save(i);
        audit.record("STOCK_ITEM_ARCHIVED", "STOCK_ITEM", id, AuditOutcome.SUCCESS, Map.of("name", i.getName()));
    }

    public ItemView receive(TenantContext ctx, String id, ReceiveInput in) {
        StockItem i = require(ctx, id);
        if (in.quantity() <= 0 || in.quantity() > 1_000_000) throw invalid("Enter how many units arrived.");
        if (in.expiry() != null && in.expiry().isBefore(today(ctx))) throw invalid("This batch has already expired.");
        String batchNo = in.batchNo() == null || in.batchNo().isBlank() ? null : in.batchNo().trim();
        StockItem.Batch b = i.getBatches().stream()
                .filter(x -> Objects.equals(x.getBatchNo(), batchNo) && Objects.equals(x.getExpiry(), in.expiry())).findFirst().orElse(null);
        if (b == null) {
            b = new StockItem.Batch();
            b.setBatchNo(batchNo);
            b.setExpiry(in.expiry());
            i.getBatches().add(b);
        }
        b.setQuantity(b.getQuantity() + in.quantity());
        if (in.costMinor() != null) b.setCostMinor(in.costMinor());
        i = items.save(i);
        log(ctx, i, StockMovement.Type.RECEIVED, in.quantity(), batchNo, null, null);
        return view(i, today(ctx));
    }

    /** Hands out stock earliest-expiry first, skipping expired batches. */
    public ItemView dispense(TenantContext ctx, String id, ChangeInput in) {
        StockItem i = require(ctx, id);
        if (in.quantity() <= 0) throw invalid("Enter how many units to give out.");
        LocalDate today = today(ctx);
        int available = usable(i, today);
        if (in.quantity() > available) throw invalid("Not enough in stock. Usable now: " + available + ".");
        int left = in.quantity();
        List<StockItem.Batch> order = i.getBatches().stream().filter(b -> b.getQuantity() > 0 && !expired(b, today))
                .sorted(Comparator.comparing(StockItem.Batch::getExpiry, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
        for (StockItem.Batch b : order) {
            if (left == 0) break;
            int take = Math.min(left, b.getQuantity());
            b.setQuantity(b.getQuantity() - take);
            left -= take;
            log(ctx, i, StockMovement.Type.DISPENSED, -take, b.getBatchNo(), clip(in.reason()), in.patientId());
        }
        i.getBatches().removeIf(b -> b.getQuantity() == 0);
        return view(items.save(i), today);
    }

    /** A counted correction (+ or −), applied to the newest batch for increases and earliest-expiry for decreases. */
    public ItemView adjust(TenantContext ctx, String id, ChangeInput in) {
        StockItem i = require(ctx, id);
        if (in.quantity() == 0) throw invalid("Enter the number of units to add or remove.");
        if (in.reason() == null || in.reason().isBlank()) throw invalid("Give a reason.");
        if (in.quantity() > 0) {
            StockItem.Batch b = i.getBatches().isEmpty() ? null : i.getBatches().get(i.getBatches().size() - 1);
            if (b == null) { b = new StockItem.Batch(); i.getBatches().add(b); }
            b.setQuantity(b.getQuantity() + in.quantity());
            items.save(i);
            log(ctx, i, StockMovement.Type.ADJUSTED, in.quantity(), b.getBatchNo(), clip(in.reason()), null);
        } else {
            int total = i.getBatches().stream().mapToInt(StockItem.Batch::getQuantity).sum();
            if (-in.quantity() > total) throw invalid("You can't remove more than is in stock (" + total + ").");
            int left = -in.quantity();
            for (StockItem.Batch b : i.getBatches().stream().sorted(Comparator.comparing(StockItem.Batch::getExpiry, Comparator.nullsLast(Comparator.naturalOrder()))).toList()) {
                if (left == 0) break;
                int take = Math.min(left, b.getQuantity());
                b.setQuantity(b.getQuantity() - take);
                left -= take;
                log(ctx, i, StockMovement.Type.ADJUSTED, -take, b.getBatchNo(), clip(in.reason()), null);
            }
            i.getBatches().removeIf(b -> b.getQuantity() == 0);
            items.save(i);
        }
        return view(i, today(ctx));
    }

    /** Takes expired batches out of stock (they stay in the movement log). */
    public ItemView removeExpired(TenantContext ctx, String id) {
        StockItem i = require(ctx, id);
        LocalDate today = today(ctx);
        for (StockItem.Batch b : new ArrayList<>(i.getBatches())) {
            if (expired(b, today) && b.getQuantity() > 0) {
                log(ctx, i, StockMovement.Type.EXPIRED_REMOVED, -b.getQuantity(), b.getBatchNo(), null, null);
                i.getBatches().remove(b);
            }
        }
        return view(items.save(i), today);
    }

    /** Takes stock out earliest-expiry first for a transfer, returning the batches taken (with their expiry). */
    public List<StockItem.Batch> takeForTransfer(TenantContext ctx, String id, int quantity, String reason) {
        StockItem i = require(ctx, id);
        if (quantity <= 0) throw invalid("Enter how many units to send.");
        LocalDate today = today(ctx);
        int available = usable(i, today);
        if (quantity > available) throw invalid("Not enough " + i.getName() + " in stock. Usable now: " + available + ".");
        int left = quantity;
        List<StockItem.Batch> taken = new ArrayList<>();
        for (StockItem.Batch b : i.getBatches().stream().filter(b -> b.getQuantity() > 0 && !expired(b, today))
                .sorted(Comparator.comparing(StockItem.Batch::getExpiry, Comparator.nullsLast(Comparator.naturalOrder()))).toList()) {
            if (left == 0) break;
            int take = Math.min(left, b.getQuantity());
            b.setQuantity(b.getQuantity() - take);
            left -= take;
            var copy = new StockItem.Batch();
            copy.setBatchNo(b.getBatchNo());
            copy.setExpiry(b.getExpiry());
            copy.setCostMinor(b.getCostMinor());
            copy.setQuantity(take);
            taken.add(copy);
            log(ctx, i, StockMovement.Type.TRANSFER_OUT, -take, b.getBatchNo(), clip(reason), null);
        }
        i.getBatches().removeIf(b -> b.getQuantity() == 0);
        items.save(i);
        return taken;
    }

    /** Adds transferred batches to the item with the same name here, creating the item if this clinic has none. */
    public ItemView receiveTransfer(TenantContext ctx, String name, StockItem.Kind kind, String unit, List<StockItem.Batch> batches, String reason) {
        StockItem i = items.findByClinicIdAndArchivedFalseOrderByNameAsc(ctx.clinicId()).stream()
                .filter(x -> x.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (i == null) {
            i = new StockItem();
            i.setOrganizationId(ctx.organizationId());
            i.setClinicId(ctx.clinicId());
            i.setName(name);
            i.setKind(kind == null ? StockItem.Kind.MEDICINE : kind);
            i.setUnit(unit);
            i = items.save(i);
        }
        for (StockItem.Batch in : batches) {
            StockItem.Batch b = i.getBatches().stream()
                    .filter(x -> Objects.equals(x.getBatchNo(), in.getBatchNo()) && Objects.equals(x.getExpiry(), in.getExpiry())).findFirst().orElse(null);
            if (b == null) {
                b = new StockItem.Batch();
                b.setBatchNo(in.getBatchNo());
                b.setExpiry(in.getExpiry());
                b.setCostMinor(in.getCostMinor());
                i.getBatches().add(b);
            }
            b.setQuantity(b.getQuantity() + in.getQuantity());
            log(ctx, i, StockMovement.Type.TRANSFER_IN, in.getQuantity(), in.getBatchNo(), clip(reason), null);
        }
        return view(items.save(i), today(ctx));
    }

    public StockItem item(TenantContext ctx, String id) { return require(ctx, id); }

    public List<StockMovement> movements(TenantContext ctx, String id) {
        require(ctx, id);
        return movements.findTop100ByClinicIdAndItemIdOrderByAtDesc(ctx.clinicId(), id);
    }

    static ItemView view(StockItem i, LocalDate today) {
        int available = usable(i, today);
        int expired = i.getBatches().stream().filter(b -> expired(b, today)).mapToInt(StockItem.Batch::getQuantity).sum();
        LocalDate next = i.getBatches().stream().filter(b -> b.getQuantity() > 0 && !expired(b, today) && b.getExpiry() != null)
                .map(StockItem.Batch::getExpiry).min(Comparator.naturalOrder()).orElse(null);
        int soon = i.getBatches().stream().filter(b -> !expired(b, today) && b.getExpiry() != null
                && !b.getExpiry().isAfter(today.plusDays(EXPIRY_WARNING_DAYS))).mapToInt(StockItem.Batch::getQuantity).sum();
        return new ItemView(i, available, expired, available <= i.getReorderLevel(), next, soon);
    }

    static int usable(StockItem i, LocalDate today) {
        return i.getBatches().stream().filter(b -> !expired(b, today)).mapToInt(StockItem.Batch::getQuantity).sum();
    }

    static boolean expired(StockItem.Batch b, LocalDate today) {
        return b.getExpiry() != null && b.getExpiry().isBefore(today);
    }

    private void log(TenantContext ctx, StockItem i, StockMovement.Type type, int qty, String batchNo, String reason, String patientId) {
        StockMovement m = new StockMovement();
        m.setClinicId(ctx.clinicId());
        m.setItemId(i.getId());
        m.setType(type);
        m.setQuantity(qty);
        m.setBatchNo(batchNo);
        m.setReason(reason);
        m.setPatientId(patientId);
        m.setByUserId(ctx.userId());
        m.setByName(users.findById(ctx.userId()).map(u -> u.getDisplayName()).orElse(null));
        m.setBalanceAfter(i.getBatches().stream().mapToInt(StockItem.Batch::getQuantity).sum());
        m.setAt(Instant.now());
        movements.save(m);
    }

    private void apply(StockItem i, ItemInput in, String name) {
        i.setName(name);
        i.setKind(in.kind() == null ? StockItem.Kind.MEDICINE : in.kind());
        i.setUnit(clip(in.unit()));
        i.setMedicationId(in.medicationId() == null || in.medicationId().isBlank() ? null : in.medicationId());
        int reorder = in.reorderLevel() == null ? 0 : in.reorderLevel();
        if (reorder < 0 || reorder > 100_000) throw invalid("The reorder level must be between 0 and 100,000.");
        i.setReorderLevel(reorder);
        if (in.priceMinor() != null && in.priceMinor() < 0) throw invalid("The price can't be negative.");
        i.setPriceMinor(in.priceMinor());
    }

    private StockItem require(TenantContext ctx, String id) {
        return items.findByIdAndClinicId(id, ctx.clinicId()).filter(i -> !i.isArchived())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "Stock item not found."));
    }

    private LocalDate today(TenantContext ctx) {
        ZoneId zone = clinics.findById(ctx.clinicId()).map(c -> {
            try { return ZoneId.of(c.getTimezone()); } catch (Exception e) { return ZoneId.of("Africa/Cairo"); }
        }).orElse(ZoneId.of("Africa/Cairo"));
        return LocalDate.now(zone);
    }

    private static String name(ItemInput in) {
        String n = in == null || in.name() == null ? "" : in.name().trim();
        if (n.isEmpty() || n.length() > 120) throw invalid("Enter the item name (up to 120 characters).");
        return n;
    }

    private static String clip(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s.length() > 200 ? s.substring(0, 200) : s;
    }

    private static BusinessException invalid(String m) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, m);
    }
}
