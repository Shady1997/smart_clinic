package com.smartclinic.medications;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * A marketed product in one country's catalogue (platform data, not tenant data). Ingredients are
 * normalised generic names (lower case, English INN) so interaction and allergy rules can match them.
 */
@Getter
@Setter
@Document("medication_catalog")
@CompoundIndexes({
        @CompoundIndex(name = "country_search", def = "{'countryCode': 1, 'searchKeys': 1}"),
        @CompoundIndex(name = "country_ingredients", def = "{'countryCode': 1, 'ingredientKey': 1}"),
        @CompoundIndex(name = "country_external", def = "{'countryCode': 1, 'externalCode': 1}", unique = true, sparse = true)
})
public class Medication {
    public enum Form { TABLET, CAPSULE, SYRUP, SUSPENSION, INJECTION, CREAM, OINTMENT, DROPS, INHALER, SPRAY, SUPPOSITORY, SACHET, OTHER }

    @Id
    private String id;
    private String countryCode;
    /** Identifier in the source dataset (e.g. national registration number). */
    private String externalCode;
    private String brandName;
    private String brandNameAr;
    private List<Ingredient> ingredients = new ArrayList<>();
    /** Sorted ingredient names joined with "+" — finds alternatives with the same composition. */
    private String ingredientKey;
    private Form form;
    private String strength;
    private String defaultRoute;
    private String atcCode;
    private boolean prescriptionOnly = true;
    private boolean controlled;
    private boolean active = true;
    private String datasetVersion;
    /** Normalised brand/generic/Arabic name prefixes for search. */
    private List<String> searchKeys = new ArrayList<>();

    @Getter
    @Setter
    public static class Ingredient {
        private String name;
        private String strength;
        /** Pharmacological classes used for allergy cross-matching, e.g. ["penicillins", "beta-lactams"]. */
        private List<String> classes = new ArrayList<>();
    }
}
