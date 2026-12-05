package com.smartclinic.cashdesk;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** End-of-day count of the cash drawer. After closing, that day's entries can't be added or voided. */
@Getter
@Setter
@Document("cash_day_closes")
@CompoundIndex(name = "clinic_day", def = "{'clinicId': 1, 'businessDate': 1}", unique = true)
public class DayClose extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String businessDate;
    private long expectedCashMinor;
    private long countedCashMinor;
    private long differenceMinor;
    private long incomeMinor;
    private long expenseMinor;
    private long refundMinor;
    private String note;
    private Instant closedAt;
    private String closedBy;
    private String closedByName;
}
