package com.smartclinic.inventory.purchasing;

import com.smartclinic.common.model.BaseDocument;
import com.smartclinic.inventory.StockItem;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Stock sent from one clinic to another in the same organization. Sending takes the units out (earliest expiry
 * first, batch numbers and expiry dates travel with them); the receiving clinic confirms arrival to add them.
 */
@Getter
@Setter
@Document("stock_transfers")
@CompoundIndexes({
        @CompoundIndex(name = "from_status", def = "{'fromClinicId': 1, 'status': 1}"),
        @CompoundIndex(name = "to_status", def = "{'toClinicId': 1, 'status': 1}")
})
public class StockTransfer extends BaseDocument {
    public enum Status { SENT, RECEIVED, CANCELLED }

    private String organizationId;
    private String number;
    private String fromClinicId;
    private String fromClinicName;
    private String toClinicId;
    private String toClinicName;
    private Status status = Status.SENT;
    private List<Line> lines = new ArrayList<>();
    private String note;
    private Instant sentAt;
    private String sentByName;
    private Instant receivedAt;
    private String receivedByName;

    @Getter
    @Setter
    public static class Line {
        private String fromItemId;
        private String itemName;
        private StockItem.Kind kind;
        private String unit;
        private int quantity;
        private List<StockItem.Batch> batches = new ArrayList<>();
    }
}
