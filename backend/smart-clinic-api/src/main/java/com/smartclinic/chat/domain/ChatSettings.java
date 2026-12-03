package com.smartclinic.chat.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** A doctor's urgent-chat offer at one clinic (SC-118). */
@Getter
@Setter
@Document("chat_settings")
@CompoundIndex(name = "clinic_doctor", def = "{'clinicId': 1, 'doctorId': 1}", unique = true)
public class ChatSettings extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String doctorId;
    private boolean enabled;
    /** Quick on/off without changing the offer, e.g. while operating. */
    private boolean acceptingNow = true;
    private long priceMinor;
    /** How long a paid session stays open. */
    private int maxDurationHours = 24;
    /** Promise shown to patients, e.g. "usually replies within 2 hours". */
    private int expectedReplyMinutes = 120;
}
