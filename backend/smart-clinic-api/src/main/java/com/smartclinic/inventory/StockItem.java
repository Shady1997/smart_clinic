package com.smartclinic.inventory;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A medicine, supply or piece of equipment the clinic keeps in stock, held in batches with their own expiry date.
 * Stock goes out earliest-expiry first; expired batches are never handed out.
 */
@Getter
@Setter
@Document("stock_items")
@CompoundIndex(name = "clinic_name", def = "{'clinicId': 1, 'name': 1}", unique = true)
public class StockItem extends BaseDocument {
    public enum Kind { MEDICINE, SUPPLY, EQUIPMENT }

    private String organizationId;
    private String clinicId;
    private String name;
    private Kind kind = Kind.MEDICINE;
    private String unit;
    private String medicationId;
    /** Warn when the usable quantity falls to this level or below. */
    private int reorderLevel;
    /** Selling price per unit, minor units (optional). */
    private Long priceMinor;
    private boolean archived;
    private List<Batch> batches = new ArrayList<>();

    @Getter
    @Setter
    public static class Batch {
        private String batchNo;
        private LocalDate expiry;
        private int quantity;
        private Long costMinor;
    }
}
