package com.smartclinic.catalog;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * A service the clinic sells (consultation, ECG, dressing, lab panel…) with its price and VAT rate. Used by the
 * invoices, the cash desk and insurance claims. Price lists give other prices for the same service, e.g. per
 * insurance company or for a contract.
 */
@Getter
@Setter
@Document("clinic_services")
@CompoundIndex(name = "clinic_code", def = "{'clinicId': 1, 'code': 1}", unique = true)
public class ServiceItem extends BaseDocument {
    private String organizationId;
    private String clinicId;
    /** Short code shown on invoices and used in imports, e.g. CONS, ECG. Unique in the clinic. */
    private String code;
    private String name;
    private String nameAr;
    /** One of the cash desk income categories (CONSULTATION, PROCEDURE, LAB, …). */
    private String category;
    private long priceMinor;
    /** VAT percent (Egypt: 0 for exempt medical services, 14 standard). */
    private int taxRatePercent;
    private Integer durationMinutes;
    /** Egyptian e-invoice item code (GS1 or EGS), needed only when e-receipts are on. */
    private String etaItemCode;
    private boolean active = true;
    private List<Price> prices = new ArrayList<>();

    @Getter
    @Setter
    public static class Price {
        /** Name of the price list, e.g. "Insurance — Misr Health" or "Staff". */
        private String list;
        private long priceMinor;
    }
}
