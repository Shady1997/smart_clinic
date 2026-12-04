package com.smartclinic.billing;

import tools.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;

/** Platform plan catalogue and VAT rates (resources/billing/plans.json). Prices are VAT-exclusive minor units. */
@Component
public class PlanCatalog {
    public enum Cycle { MONTHLY, YEARLY }
    public enum Feature { AI, URGENT_CHAT, FOLLOWUP }

    public record Text(String en, String ar) {}
    public record Limits(int clinics, int doctors, int staff, int aiRequestsPerMonth) {}
    public record Plan(String code, boolean selectable, int rank, Integer trialDays, Text name, Text description, Limits limits,
                       Set<Feature> features, Map<String, Map<Cycle, Long>> prices) {
        public Optional<Long> price(String currency, Cycle cycle) {
            var byCycle = prices == null ? null : prices.get(currency);
            return Optional.ofNullable(byCycle == null ? null : byCycle.get(cycle));
        }
    }
    record File(List<Plan> plans, Map<String, BigDecimal> vatRates) {}

    public static final String TRIAL = "TRIAL";
    private final Map<String, Plan> plans = new LinkedHashMap<>();
    private final Map<String, BigDecimal> vat;

    public PlanCatalog(ObjectMapper mapper) throws IOException {
        File f;
        try (var in = new ClassPathResource("billing/plans.json").getInputStream()) {
            f = mapper.readerFor(File.class)
                    .without(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    // Jackson 3 rejects absent numbers (e.g. the trial plan has no "rank"); treat them as 0 like Jackson 2 did.
                    .without(tools.jackson.databind.DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .readValue(in);
        }
        f.plans().forEach(p -> plans.put(p.code(), p));
        this.vat = f.vatRates() == null ? Map.of() : f.vatRates();
        if (!plans.containsKey(TRIAL)) throw new IllegalStateException("plans.json must define TRIAL");
    }

    public Plan require(String code) {
        var p = plans.get(code);
        if (p == null) throw new IllegalArgumentException("Unknown plan " + code);
        return p;
    }

    public Optional<Plan> find(String code) { return Optional.ofNullable(code == null ? null : plans.get(code)); }

    public List<Plan> selectable() {
        return plans.values().stream().filter(Plan::selectable).sorted(Comparator.comparingInt(Plan::rank)).toList();
    }

    /** The organization's currency if the plan is priced in it, otherwise USD. */
    public String currencyFor(Plan plan, String preferred) {
        return plan.prices() != null && plan.prices().containsKey(preferred) ? preferred : "USD";
    }

    public BigDecimal vatRate(String countryCode) {
        return vat.getOrDefault(countryCode, BigDecimal.ZERO);
    }
}
