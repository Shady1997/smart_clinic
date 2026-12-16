package com.smartclinic.catalog;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.cashdesk.CashService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.*;

/** The clinic's services and prices. */
@Service
public class CatalogService {
    public record PriceInput(String list, long priceMinor) {}
    public record ServiceInput(String code, String name, String nameAr, String category, long priceMinor, Integer taxRatePercent,
                               Integer durationMinutes, String etaItemCode, Boolean active, List<PriceInput> prices) {}

    static final Set<Integer> TAX_RATES = Set.of(0, 5, 10, 14);
    private final ServiceItemRepository repo;
    private final AuditService audit;

    public CatalogService(ServiceItemRepository repo, AuditService audit) {
        this.repo = repo;
        this.audit = audit;
    }

    public List<ServiceItem> list(TenantContext ctx) { return repo.findByClinicIdOrderByCategoryAscNameAsc(ctx.clinicId()); }

    public ServiceItem create(TenantContext ctx, ServiceInput in) {
        var s = new ServiceItem();
        s.setOrganizationId(ctx.organizationId());
        s.setClinicId(ctx.clinicId());
        apply(s, in);
        s = save(s);
        audit.record("SERVICE_CREATED", "ClinicService", s.getId(), AuditOutcome.SUCCESS, Map.of("code", s.getCode(), "priceMinor", s.getPriceMinor()));
        return s;
    }

    public ServiceItem update(TenantContext ctx, String id, ServiceInput in) {
        var s = require(ctx, id);
        long oldPrice = s.getPriceMinor();
        apply(s, in);
        s = save(s);
        audit.record("SERVICE_UPDATED", "ClinicService", s.getId(), AuditOutcome.SUCCESS, Map.of("code", s.getCode(), "oldPriceMinor", oldPrice, "priceMinor", s.getPriceMinor()));
        return s;
    }

    public ServiceItem require(TenantContext ctx, String id) {
        return repo.findByIdAndClinicId(id, ctx.clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This service was not found."));
    }

    /** The price for a list ("" or null = the normal price). */
    public static long priceFor(ServiceItem s, String list) {
        if (list == null || list.isBlank()) return s.getPriceMinor();
        return s.getPrices().stream().filter(p -> p.getList().equalsIgnoreCase(list.trim())).map(ServiceItem.Price::getPriceMinor)
                .findFirst().orElse(s.getPriceMinor());
    }

    private ServiceItem save(ServiceItem s) {
        try {
            return repo.save(s);
        } catch (DuplicateKeyException e) {
            throw invalid("Another service already uses the code " + s.getCode() + ".");
        }
    }

    static void apply(ServiceItem s, ServiceInput in) {
        String code = in.code() == null ? "" : in.code().trim().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z0-9][A-Z0-9_-]{0,19}")) throw invalid("Enter a short code with letters and numbers, e.g. CONS or ECG.");
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 120) throw invalid("Enter the service name (up to 120 characters).");
        String category = in.category() == null || in.category().isBlank() ? "OTHER" : in.category().trim();
        if (!CashService.INCOME_CATEGORIES.contains(category)) throw invalid("Choose a category from the list.");
        if (in.priceMinor() < 0 || in.priceMinor() > 100_000_000L) throw invalid("Enter a price of zero or more.");
        int tax = in.taxRatePercent() == null ? 0 : in.taxRatePercent();
        if (!TAX_RATES.contains(tax)) throw invalid("VAT must be 0, 5, 10 or 14 percent.");
        if (in.durationMinutes() != null && (in.durationMinutes() < 5 || in.durationMinutes() > 480)) throw invalid("Duration must be between 5 and 480 minutes.");
        List<ServiceItem.Price> prices = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (PriceInput p : in.prices() == null ? List.<PriceInput>of() : in.prices()) {
            String list = p.list() == null ? "" : p.list().strip();
            if (list.isEmpty() || list.length() > 60) throw invalid("Give every price list a name (up to 60 characters).");
            if (!seen.add(list.toLowerCase(Locale.ROOT))) throw invalid("The price list \"" + list + "\" is listed twice.");
            if (p.priceMinor() < 0 || p.priceMinor() > 100_000_000L) throw invalid("Enter a price of zero or more.");
            var price = new ServiceItem.Price();
            price.setList(list);
            price.setPriceMinor(p.priceMinor());
            prices.add(price);
        }
        s.setCode(code);
        s.setName(name);
        s.setNameAr(in.nameAr() == null || in.nameAr().isBlank() ? null : in.nameAr().strip());
        s.setCategory(category);
        s.setPriceMinor(in.priceMinor());
        s.setTaxRatePercent(tax);
        s.setDurationMinutes(in.durationMinutes());
        s.setEtaItemCode(in.etaItemCode() == null || in.etaItemCode().isBlank() ? null : in.etaItemCode().trim());
        s.setActive(in.active() == null || in.active());
        s.setPrices(prices);
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
