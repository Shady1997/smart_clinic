package com.smartclinic.inventory.purchasing;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.inventory.InventoryService;
import com.smartclinic.inventory.StockItem;
import com.smartclinic.patients.service.ClinicSequenceService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class PurchasingService {
    public record SupplierInput(String name, String contactName, String phone, String email, String taxId, String address, String note) {}
    public record LineInput(String itemId, int quantity, long unitCostMinor) {}
    public record OrderInput(String supplierId, List<LineInput> lines, LocalDate expectedOn, String note) {}
    public record ReceiveLine(int line, int quantity, String batchNo, LocalDate expiry) {}
    public record Suggestion(String itemId, String name, String unit, int available, int reorderLevel, int suggested, Long lastCostMinor) {}
    public record TransferLineInput(String itemId, int quantity) {}
    public record TransferInput(String toClinicId, List<TransferLineInput> lines, String note) {}

    static final int MAX_LINES = 100;

    private final MongoTemplate mongo;
    private final InventoryService inventory;
    private final ClinicRepository clinics;
    private final ClinicSequenceService sequences;
    private final ClinicalAccess names;
    private final AuditService audit;

    public PurchasingService(MongoTemplate mongo, InventoryService inventory, ClinicRepository clinics, ClinicSequenceService sequences,
                             ClinicalAccess names, AuditService audit) {
        this.mongo = mongo;
        this.inventory = inventory;
        this.clinics = clinics;
        this.sequences = sequences;
        this.names = names;
        this.audit = audit;
    }

    // ── Suppliers (shared across the organization's clinics) ──

    public List<Supplier> suppliers(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("organizationId").is(ctx.organizationId()).and("archived").ne(true)).with(Sort.by("name")), Supplier.class);
    }

    public Supplier saveSupplier(TenantContext ctx, String id, SupplierInput in) {
        Supplier s = id == null ? new Supplier() : requireSupplier(ctx, id);
        String name = in == null || in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 120) throw invalid("Enter the supplier's name (up to 120 characters).");
        if (in.email() != null && !in.email().isBlank() && !in.email().strip().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw invalid("Enter a valid email address.");
        s.setOrganizationId(ctx.organizationId());
        s.setName(name);
        s.setContactName(clip(in.contactName(), 120));
        s.setPhone(clip(in.phone(), 30));
        s.setEmail(clip(in.email(), 120));
        s.setTaxId(clip(in.taxId(), 40));
        s.setAddress(clip(in.address(), 300));
        s.setNote(clip(in.note(), 500));
        s = mongo.save(s);
        audit.record(id == null ? "SUPPLIER_CREATED" : "SUPPLIER_UPDATED", "Supplier", s.getId(), AuditOutcome.SUCCESS, Map.of());
        return s;
    }

    public void archiveSupplier(TenantContext ctx, String id) {
        Supplier s = requireSupplier(ctx, id);
        s.setArchived(true);
        mongo.save(s);
    }

    // ── Purchase orders ──

    public List<PurchaseOrder> orders(TenantContext ctx, boolean open) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId());
        if (open) c = c.and("status").in(PurchaseOrder.Status.DRAFT, PurchaseOrder.Status.ORDERED, PurchaseOrder.Status.PARTLY_RECEIVED);
        return mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200), PurchaseOrder.class);
    }

    /** Items at or below their reorder level, with a quantity that brings them back to twice that level. */
    public List<Suggestion> suggestions(TenantContext ctx) {
        return inventory.overview(ctx).items().stream().filter(InventoryService.ItemView::low).map(v -> {
            StockItem i = v.item();
            int target = Math.max(i.getReorderLevel() * 2, 1);
            Long cost = i.getBatches().stream().map(StockItem.Batch::getCostMinor).filter(java.util.Objects::nonNull).reduce((a, b) -> b).orElse(null);
            return new Suggestion(i.getId(), i.getName(), i.getUnit(), v.available(), i.getReorderLevel(), Math.max(target - v.available(), 1), cost);
        }).toList();
    }

    public PurchaseOrder createOrder(TenantContext ctx, OrderInput in) {
        var o = new PurchaseOrder();
        o.setOrganizationId(ctx.organizationId());
        o.setClinicId(ctx.clinicId());
        o.setByName(names.displayName(ctx.userId()));
        apply(ctx, o, in);
        o = mongo.save(o);
        audit.record("PURCHASE_ORDER_CREATED", "PurchaseOrder", o.getId(), AuditOutcome.SUCCESS, Map.of());
        return o;
    }

    public PurchaseOrder updateOrder(TenantContext ctx, String id, OrderInput in) {
        var o = requireOrder(ctx, id);
        if (o.getStatus() != PurchaseOrder.Status.DRAFT) throw invalid("Only a draft order can be changed.");
        apply(ctx, o, in);
        return mongo.save(o);
    }

    public PurchaseOrder place(TenantContext ctx, String id) {
        var o = requireOrder(ctx, id);
        if (o.getStatus() != PurchaseOrder.Status.DRAFT) throw invalid("This order was already placed.");
        o.setStatus(PurchaseOrder.Status.ORDERED);
        o.setOrderedAt(Instant.now());
        o.setNumber("PO-" + Year.now().getValue() + "-" + String.format("%05d", sequences.next(ctx.clinicId(), "purchase-order")));
        o = mongo.save(o);
        audit.record("PURCHASE_ORDER_PLACED", "PurchaseOrder", id, AuditOutcome.SUCCESS, Map.of("number", o.getNumber()));
        return o;
    }

    public PurchaseOrder receive(TenantContext ctx, String id, List<ReceiveLine> lines) {
        var o = requireOrder(ctx, id);
        if (o.getStatus() != PurchaseOrder.Status.ORDERED && o.getStatus() != PurchaseOrder.Status.PARTLY_RECEIVED) {
            throw invalid("Place the order before receiving it.");
        }
        if (lines == null || lines.isEmpty()) throw invalid("Enter what arrived.");
        for (ReceiveLine r : lines) {
            if (r.line() < 0 || r.line() >= o.getLines().size()) throw invalid("Enter what arrived.");
            var l = o.getLines().get(r.line());
            if (r.quantity() <= 0) continue;
            if (l.getReceived() + r.quantity() > l.getQuantity()) {
                throw invalid("More " + l.getItemName() + " than ordered (" + (l.getQuantity() - l.getReceived()) + " still expected).");
            }
        }
        for (ReceiveLine r : lines) {
            if (r.quantity() <= 0) continue;
            var l = o.getLines().get(r.line());
            inventory.receive(ctx, l.getItemId(), new InventoryService.ReceiveInput(r.quantity(), r.batchNo(), r.expiry(), l.getUnitCostMinor()));
            l.setReceived(l.getReceived() + r.quantity());
        }
        boolean all = o.getLines().stream().allMatch(l -> l.getReceived() >= l.getQuantity());
        o.setStatus(all ? PurchaseOrder.Status.RECEIVED : PurchaseOrder.Status.PARTLY_RECEIVED);
        if (all) o.setReceivedAt(Instant.now());
        o = mongo.save(o);
        audit.record("PURCHASE_ORDER_RECEIVED", "PurchaseOrder", id, AuditOutcome.SUCCESS, Map.of("complete", String.valueOf(all)));
        return o;
    }

    public PurchaseOrder cancelOrder(TenantContext ctx, String id) {
        var o = requireOrder(ctx, id);
        if (o.getStatus() == PurchaseOrder.Status.RECEIVED || o.getStatus() == PurchaseOrder.Status.PARTLY_RECEIVED) {
            throw invalid("Stock from this order has already arrived, so it can't be cancelled.");
        }
        o.setStatus(PurchaseOrder.Status.CANCELLED);
        return mongo.save(o);
    }

    private void apply(TenantContext ctx, PurchaseOrder o, OrderInput in) {
        if (in == null) throw invalid("Choose the supplier.");
        Supplier s = requireSupplier(ctx, in.supplierId());
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > MAX_LINES) throw invalid("Add between 1 and 100 items.");
        List<PurchaseOrder.Line> lines = new ArrayList<>();
        long total = 0;
        for (LineInput li : in.lines()) {
            if (li.quantity() <= 0 || li.quantity() > 1_000_000) throw invalid("Enter how many units to order.");
            if (li.unitCostMinor() < 0) throw invalid("The price can't be negative.");
            StockItem item = inventory.item(ctx, li.itemId());
            var l = new PurchaseOrder.Line();
            l.setItemId(item.getId());
            l.setItemName(item.getName());
            l.setUnit(item.getUnit());
            l.setQuantity(li.quantity());
            l.setUnitCostMinor(li.unitCostMinor());
            total += li.unitCostMinor() * li.quantity();
            lines.add(l);
        }
        o.setSupplierId(s.getId());
        o.setSupplierName(s.getName());
        o.setLines(lines);
        o.setTotalMinor(total);
        o.setExpectedOn(in.expectedOn());
        o.setNote(clip(in.note(), 500));
    }

    // ── Transfers between the organization's clinics ──

    public List<StockTransfer> transfers(TenantContext ctx) {
        return mongo.find(new Query(new Criteria().orOperator(Criteria.where("fromClinicId").is(ctx.clinicId()), Criteria.where("toClinicId").is(ctx.clinicId())))
                .with(Sort.by(Sort.Direction.DESC, "sentAt")).limit(200), StockTransfer.class);
    }

    public StockTransfer send(TenantContext ctx, TransferInput in) {
        if (in == null || in.toClinicId() == null) throw invalid("Choose the clinic to send to.");
        if (in.toClinicId().equals(ctx.clinicId())) throw invalid("Choose a different clinic.");
        var to = clinics.findById(in.toClinicId()).filter(c -> ctx.organizationId().equals(c.getOrganizationId()))
                .orElseThrow(() -> invalid("Choose one of your organization's clinics."));
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > MAX_LINES) throw invalid("Add between 1 and 100 items.");
        // Check everything first so a transfer is never half-sent.
        Map<String, Integer> available = new java.util.HashMap<>();
        inventory.overview(ctx).items().forEach(v -> available.put(v.item().getId(), v.available()));
        Map<String, Integer> wanted = new java.util.HashMap<>();
        for (TransferLineInput li : in.lines()) {
            if (li.quantity() <= 0) throw invalid("Enter how many units to send.");
            StockItem item = inventory.item(ctx, li.itemId());
            int total = wanted.merge(item.getId(), li.quantity(), Integer::sum);
            int have = available.getOrDefault(item.getId(), 0);
            if (total > have) throw invalid("Not enough " + item.getName() + " in stock. Usable now: " + have + ".");
        }
        var t = new StockTransfer();
        t.setOrganizationId(ctx.organizationId());
        t.setNumber("TR-" + Year.now().getValue() + "-" + String.format("%05d", sequences.next(ctx.organizationId(), "stock-transfer")));
        t.setFromClinicId(ctx.clinicId());
        t.setFromClinicName(clinics.findById(ctx.clinicId()).map(c -> c.getName()).orElse(null));
        t.setToClinicId(to.getId());
        t.setToClinicName(to.getName());
        t.setNote(clip(in.note(), 500));
        String reason = "Transfer " + t.getNumber() + " to " + to.getName();
        for (TransferLineInput li : in.lines()) {
            StockItem item = inventory.item(ctx, li.itemId());
            var l = new StockTransfer.Line();
            l.setFromItemId(item.getId());
            l.setItemName(item.getName());
            l.setKind(item.getKind());
            l.setUnit(item.getUnit());
            l.setQuantity(li.quantity());
            l.setBatches(inventory.takeForTransfer(ctx, item.getId(), li.quantity(), reason));
            t.getLines().add(l);
        }
        t.setSentAt(Instant.now());
        t.setSentByName(names.displayName(ctx.userId()));
        t = mongo.save(t);
        audit.record("STOCK_TRANSFER_SENT", "StockTransfer", t.getId(), AuditOutcome.SUCCESS, Map.of("to", to.getId()));
        return t;
    }

    /** Confirmed by the receiving clinic. */
    public StockTransfer receiveTransfer(TenantContext ctx, String id) {
        var t = requireTransfer(id);
        if (!ctx.clinicId().equals(t.getToClinicId())) throw invalid("Only the receiving clinic can confirm this transfer.");
        if (t.getStatus() != StockTransfer.Status.SENT) throw invalid("This transfer is already closed.");
        for (var l : t.getLines()) inventory.receiveTransfer(ctx, l.getItemName(), l.getKind(), l.getUnit(), l.getBatches(), "Transfer " + t.getNumber() + " from " + t.getFromClinicName());
        t.setStatus(StockTransfer.Status.RECEIVED);
        t.setReceivedAt(Instant.now());
        t.setReceivedByName(names.displayName(ctx.userId()));
        t = mongo.save(t);
        audit.record("STOCK_TRANSFER_RECEIVED", "StockTransfer", id, AuditOutcome.SUCCESS, Map.of());
        return t;
    }

    /** The sending clinic can take a transfer back while it hasn't arrived; the units return to its stock. */
    public StockTransfer cancelTransfer(TenantContext ctx, String id) {
        var t = requireTransfer(id);
        if (!ctx.clinicId().equals(t.getFromClinicId())) throw invalid("Only the sending clinic can cancel this transfer.");
        if (t.getStatus() != StockTransfer.Status.SENT) throw invalid("This transfer is already closed.");
        for (var l : t.getLines()) inventory.receiveTransfer(ctx, l.getItemName(), l.getKind(), l.getUnit(), l.getBatches(), "Transfer " + t.getNumber() + " cancelled");
        t.setStatus(StockTransfer.Status.CANCELLED);
        t = mongo.save(t);
        audit.record("STOCK_TRANSFER_CANCELLED", "StockTransfer", id, AuditOutcome.SUCCESS, Map.of());
        return t;
    }

    private StockTransfer requireTransfer(String id) {
        var t = mongo.findById(id, StockTransfer.class);
        if (t == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This transfer was not found.");
        return t;
    }

    private PurchaseOrder requireOrder(TenantContext ctx, String id) {
        var o = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), PurchaseOrder.class);
        if (o == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This purchase order was not found.");
        return o;
    }

    private Supplier requireSupplier(TenantContext ctx, String id) {
        var s = id == null ? null : mongo.findOne(new Query(Criteria.where("_id").is(id).and("organizationId").is(ctx.organizationId())), Supplier.class);
        if (s == null || s.isArchived()) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This supplier was not found.");
        return s;
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) return null;
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
