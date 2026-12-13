package com.smartclinic.prescriptions.sets;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * A saved group of medicines with their usual dose (e.g. "Diabetes — first line"), applied to a prescription in one
 * click. Shared with the whole clinic. Applying a set only fills the draft; the doctor still reviews, the safety
 * checks still run, and nothing is prescribed until the doctor finalizes.
 */
@Getter
@Setter
@Document("prescription_sets")
@CompoundIndex(name = "clinic_name", def = "{'clinicId': 1, 'name': 1}", unique = true)
public class RxSet extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String name;
    private String createdByName;
    private List<Item> items = new ArrayList<>();
    private int timesUsed;

    @Getter
    @Setter
    public static class Item {
        private String medicationId;
        private String label;
        private String dose;
        private String route;
        private String frequency;
        private String duration;
        private String quantity;
        private String instructions;
        private boolean asNeeded;
    }
}
