package com.smartclinic.medications;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class MedicationService {
    public record DatasetInfo(MedicationDataset catalog, MedicationDataset interactions) {
        public boolean demo() { return catalog != null && catalog.isDemo() || interactions != null && interactions.isDemo(); }
    }

    private final MedicationRepository medications;
    private final MedicationDatasetRepository datasets;
    private final DrugInteractionRepository interactions;
    private final MongoTemplate mongo;

    public MedicationService(MedicationRepository medications, MedicationDatasetRepository datasets,
                             DrugInteractionRepository interactions, MongoTemplate mongo) {
        this.medications = medications;
        this.datasets = datasets;
        this.interactions = interactions;
        this.mongo = mongo;
    }

    /** Prefix search on brand, generic and Arabic names; every word must match. */
    public List<Medication> search(String countryCode, String q) {
        String norm = SafetyEngine.norm(q);
        if (norm.length() < 2) return List.of();
        String[] words = norm.split(" ");
        Query query = new Query(Criteria.where("countryCode").is(countryCode).and("active").is(true)
                .and("searchKeys").all((Object[]) Arrays.stream(words).filter(w -> w.length() >= 2).map(w -> w.length() > 20 ? w.substring(0, 20) : w).toArray(String[]::new)))
                .with(Sort.by("brandName")).limit(25);
        return mongo.find(query, Medication.class);
    }

    public Medication get(String countryCode, String id) {
        return medications.findByIdAndCountryCode(id, countryCode)
                .orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND, "Medicine not found."));
    }

    /** Other products with exactly the same active ingredients (e.g. a cheaper or available brand). */
    public List<Medication> alternatives(String countryCode, String id) {
        var m = get(countryCode, id);
        return medications.findTop50ByCountryCodeAndIngredientKeyAndActiveTrue(countryCode, m.getIngredientKey()).stream()
                .filter(x -> !x.getId().equals(id)).toList();
    }

    public DatasetInfo datasets(String countryCode) {
        return new DatasetInfo(datasets.findById(countryCode).orElse(null), datasets.findById("INTERACTIONS").orElse(null));
    }

    /** Every ingredient and class name in the country's catalogue — lets the engine recognise allergy words. */
    public Set<String> knownTerms(String countryCode) {
        Set<String> out = new HashSet<>();
        Query q = new Query(Criteria.where("countryCode").is(countryCode));
        out.addAll(mongo.findDistinct(q, "ingredients.name", Medication.class, String.class));
        out.addAll(mongo.findDistinct(q, "ingredients.classes", Medication.class, String.class));
        return out;
    }

    public List<DrugInteraction> interactionsAmong(Set<String> terms) {
        return interactions.findByAInAndBIn(terms, terms);
    }
}
