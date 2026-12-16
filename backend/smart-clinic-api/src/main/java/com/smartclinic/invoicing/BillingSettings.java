package com.smartclinic.invoicing;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** Per-clinic invoice and tax settings, including the Egyptian e-receipt (ETA) connection. */
@Getter
@Setter
@Document("billing_settings")
public class BillingSettings extends BaseDocument {
    @Indexed(unique = true)
    private String clinicId;
    private String organizationId;
    private String legalName;
    /** Tax registration number (RIN), 9 digits in Egypt. */
    private String taxRegistrationNumber;
    private String branchCode = "0";
    /** ETA activity code, e.g. 8620 (medical and dental practice). */
    private String activityCode = "8620";
    private int paymentTermsDays = 0;
    private String invoiceFooter;
    /** Send an e-receipt to the Egyptian Tax Authority for every issued invoice (also needs ETA_ENABLED=true). */
    private boolean etaEnabled;
    private String etaClientId;
    private String etaClientSecretEncrypted;
    /** POS registration from the ETA portal: device serial and OS version. */
    private String etaPosSerial;
    private String etaPosOsVersion = "os";
    private String etaPosModel = "Smart Clinic";
}
