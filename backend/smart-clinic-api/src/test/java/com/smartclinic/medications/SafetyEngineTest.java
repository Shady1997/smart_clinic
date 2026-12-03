package com.smartclinic.medications;

import org.junit.jupiter.api.Test;

import java.util.*;

import static com.smartclinic.medications.SafetyEngine.*;
import static org.assertj.core.api.Assertions.assertThat;

class SafetyEngineTest {
    static final Set<String> KNOWN = Set.of("warfarin", "aspirin", "ibuprofen", "amoxicillin", "clarithromycin", "simvastatin",
            "paracetamol", "penicillins", "nsaids", "macrolides", "statins");

    static DrugInteraction rule(String a, String b, DrugInteraction.Severity s) {
        var r = new DrugInteraction();
        r.setA(a.compareTo(b) < 0 ? a : b);
        r.setB(a.compareTo(b) < 0 ? b : a);
        r.setSeverity(s);
        r.setEffect("effect");
        return r;
    }

    static final List<DrugInteraction> RULES = List.of(
            rule("class:nsaids", "warfarin", DrugInteraction.Severity.MAJOR),
            rule("clarithromycin", "simvastatin", DrugInteraction.Severity.CONTRAINDICATED),
            rule("aspirin", "ibuprofen", DrugInteraction.Severity.MODERATE));

    static Item item(String key, String name, String ingredient, String... classes) {
        return new Item(key, name, List.of(new Ingredient(ingredient, List.of(classes))), true);
    }

    static List<Alert> run(List<Item> rx, List<Item> current, List<Allergy> allergies) {
        return check(new Input(rx, current, List.of(), allergies, KNOWN, true, true, false),
                terms -> RULES.stream().filter(r -> terms.contains(r.getA()) && terms.contains(r.getB())).toList());
    }

    @Test
    void classRuleCatchesNsaidWithCurrentWarfarin() {
        var alerts = run(List.of(item("1", "Brufen", "ibuprofen", "nsaids")), List.of(item("current:0", "Marevan", "warfarin")), List.of());
        assertThat(alerts).anySatisfy(a -> {
            assertThat(a.type()).isEqualTo(Type.INTERACTION);
            assertThat(a.level()).isEqualTo(Level.BLOCKING);
            assertThat(a.params().get("otherIsCurrent")).isEqualTo("true");
        });
    }

    @Test
    void contraindicatedPairIsBlockingAndModerateIsWarning() {
        assertThat(run(List.of(item("1", "Klacid", "clarithromycin", "macrolides"), item("2", "Zocor", "simvastatin", "statins")), List.of(), List.of()))
                .extracting(Alert::level).containsExactly(Level.BLOCKING);
        assertThat(run(List.of(item("1", "Aspocid", "aspirin", "nsaids"), item("2", "Brufen", "ibuprofen", "nsaids")), List.of(), List.of()))
                .filteredOn(a -> a.type() == Type.INTERACTION).extracting(Alert::level).containsExactly(Level.WARNING);
    }

    @Test
    void allergyMatchesByClassInEnglishAndArabic() {
        var augmentin = item("1", "Augmentin", "amoxicillin", "penicillins", "beta-lactams");
        for (String text : List.of("Penicillin", "penicillin allergy - rash", "حساسية من البنسلين", "بنسلين")) {
            assertThat(run(List.of(augmentin), List.of(), List.of(new Allergy("a", text))))
                    .as(text).anySatisfy(a -> { assertThat(a.type()).isEqualTo(Type.ALLERGY); assertThat(a.level()).isEqualTo(Level.BLOCKING); });
        }
        assertThat(run(List.of(item("1", "Panadol", "paracetamol")), List.of(), List.of(new Allergy("a", "Penicillin"))))
                .noneMatch(a -> a.type() == Type.ALLERGY);
    }

    @Test
    void unknownAllergiesAreFlaggedButFoodAllergiesAreNot() {
        var alerts = run(List.of(item("1", "Panadol", "paracetamol")), List.of(),
                List.of(new Allergy("food", "Peanuts"), new Allergy("arabic-food", "حساسية من البيض"), new Allergy("odd", "Xyzomab")));
        assertThat(alerts).filteredOn(a -> a.type() == Type.UNMATCHED_ALLERGY).extracting(Alert::code).containsExactly("UNMATCHED_ALLERGY:odd");
    }

    @Test
    void duplicatesUnverifiedItemsAndMissingDataAreNeverSilent() {
        var alerts = run(List.of(item("1", "Panadol", "paracetamol"), item("2", "Abimol", "paracetamol"),
                new Item("3", "Some local syrup", List.of(), false)), List.of(), List.of());
        assertThat(alerts).extracting(Alert::type).contains(Type.DUPLICATE, Type.UNVERIFIED_ITEM);

        var noData = check(new Input(List.of(item("1", "Panadol", "paracetamol")), List.of(), List.of(), List.of(), KNOWN, true, false, true),
                t -> List.of());
        assertThat(noData).extracting(Alert::type).contains(Type.DATA_UNAVAILABLE, Type.DEMO_DATA);
        assertThat(noData).filteredOn(a -> a.type() == Type.DATA_UNAVAILABLE).extracting(Alert::level).containsExactly(Level.BLOCKING);
    }
}
