package com.smartclinic.inventory;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Every change to stock, for the stock card and audits. quantity is + for in, − for out. */
@Getter
@Setter
@Document("stock_movements")
public class StockMovement extends BaseDocument {
    public enum Type { RECEIVED, DISPENSED, ADJUSTED, EXPIRED_REMOVED, TRANSFER_OUT, TRANSFER_IN }

    private String clinicId;
    @Indexed
    private String itemId;
    private Type type;
    private int quantity;
    private String batchNo;
    private String reason;
    private String patientId;
    private String byUserId;
    private String byName;
    private int balanceAfter;
    private Instant at;
}
