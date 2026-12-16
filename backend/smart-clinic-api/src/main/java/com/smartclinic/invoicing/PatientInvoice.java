package com.smartclinic.invoicing;

import com.smartclinic.cashdesk.CashEntry;
import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A bill to a patient: lines from the service catalog, VAT, payments (each one a cash desk receipt), an optional
 * instalment plan and the outstanding balance. Draft invoices can be edited; issued ones only paid or voided.
 */
@Getter
@Setter
@Document("patient_invoices")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_number", def = "{'clinicId': 1, 'number': 1}", unique = true, partialFilter = "{ 'number': { '$exists': true } }"),
        @CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "clinic_status", def = "{'clinicId': 1, 'status': 1, 'issuedAt': -1}")
})
public class PatientInvoice extends BaseDocument {
    public enum Status { DRAFT, ISSUED, PARTIALLY_PAID, PAID, VOID }

    private String organizationId;
    private String clinicId;
    /** INV-000123, given when issued. */
    private String number;
    private String patientId;
    private String patientName;
    private String medicalRecordNumber;
    private String appointmentId;
    private String visitId;
    private String doctorName;
    private String priceList;
    private String currency;
    private Status status = Status.DRAFT;
    private List<Line> lines = new ArrayList<>();
    private long subtotalMinor;
    private long discountMinor;
    private long taxMinor;
    private long totalMinor;
    private long paidMinor;
    private long balanceMinor;
    private String note;
    private LocalDate dueDate;
    private Instant issuedAt;
    private String issuedBy;
    private Instant voidedAt;
    private String voidReason;
    private List<Instalment> instalments = new ArrayList<>();
    private List<Payment> payments = new ArrayList<>();
    private EReceipt etaReceipt;

    @Getter
    @Setter
    public static class Line {
        private String serviceId;
        private String code;
        private String description;
        private String category;
        private int quantity = 1;
        private long unitPriceMinor;
        private long discountMinor;
        private int taxRatePercent;
        private long taxMinor;
        private long totalMinor;
        private String etaItemCode;
    }

    @Getter
    @Setter
    public static class Instalment {
        private LocalDate dueDate;
        private long amountMinor;
        private long paidMinor;
    }

    @Getter
    @Setter
    public static class Payment {
        private String cashEntryId;
        private Long receiptNumber;
        private long amountMinor;
        private CashEntry.Method method;
        private Instant at;
        private String by;
        private boolean voided;
        private String voidReason;
    }

    /** Egyptian Tax Authority e-receipt for this invoice (only when the clinic turned e-receipts on). */
    @Getter
    @Setter
    public static class EReceipt {
        public enum Status { QUEUED, SUBMITTED, VALID, REJECTED, FAILED }
        private Status status;
        private String uuid;
        private String submissionId;
        private Instant submittedAt;
        private String error;
    }
}
