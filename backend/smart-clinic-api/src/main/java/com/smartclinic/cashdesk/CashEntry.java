package com.smartclinic.cashdesk;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One line in the clinic's cash book: money received at the clinic (with a numbered receipt), an expense,
 * or a refund. Entries are never edited or deleted; a mistake is voided with a reason and stays visible.
 */
@Getter
@Setter
@Document("cash_entries")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_day", def = "{'clinicId': 1, 'businessDate': 1}"),
        @CompoundIndex(name = "clinic_receipt", def = "{'clinicId': 1, 'receiptNumber': 1}", unique = true,
                partialFilter = "{ 'receiptNumber': { '$exists': true } }"),
        @CompoundIndex(name = "clinic_appointment", def = "{'clinicId': 1, 'appointmentId': 1}")
})
public class CashEntry extends BaseDocument {
    public enum Type { INCOME, EXPENSE, REFUND }
    public enum Method { CASH, CARD, WALLET, INSTAPAY, BANK_TRANSFER, OTHER }

    private String organizationId;
    private String clinicId;
    private Type type;
    private long amountMinor;
    private String currency;
    private Method method;
    private String category;
    private String description;
    private String patientId;
    private String patientName;
    private String medicalRecordNumber;
    private String appointmentId;
    private String doctorId;
    private String doctorName;
    /** Receipt number for INCOME and REFUND, per clinic: 1, 2, 3… */
    private Long receiptNumber;
    /** Points the patient used on this payment, and the discount they gave (amountMinor is after the discount). */
    private Integer pointsRedeemed;
    private Long pointsDiscountMinor;
    /** The clinic's local date (yyyy-MM-dd) the entry belongs to. */
    private String businessDate;
    private Instant recordedAt;
    private String recordedBy;
    private String recordedByName;
    private boolean voided;
    private String voidReason;
    private Instant voidedAt;
    private String voidedBy;
}
