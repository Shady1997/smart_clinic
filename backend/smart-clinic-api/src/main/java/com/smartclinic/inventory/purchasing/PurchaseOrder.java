package com.smartclinic.inventory.purchasing;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** An order to a supplier; receiving it (all at once or in parts) adds the batches to the clinic's stock. */
@Getter
@Setter
@Document("purchase_orders")
@CompoundIndex(name = "clinic_status", def = "{'clinicId': 1, 'status': 1, 'createdAt': -1}")
public class PurchaseOrder extends BaseDocument {
    public enum Status { DRAFT, ORDERED, PARTLY_RECEIVED, RECEIVED, CANCELLED }

    private String organizationId;
    private String clinicId;
    private String number;
    private String supplierId;
    private String supplierName;
    private Status status = Status.DRAFT;
    private List<Line> lines = new ArrayList<>();
    private LocalDate expectedOn;
    private String note;
    private long totalMinor;
    private Instant orderedAt;
    private Instant receivedAt;
    private String byName;

    @Getter
    @Setter
    public static class Line {
        private String itemId;
        private String itemName;
        private String unit;
        private int quantity;
        private int received;
        private long unitCostMinor;
    }
}
