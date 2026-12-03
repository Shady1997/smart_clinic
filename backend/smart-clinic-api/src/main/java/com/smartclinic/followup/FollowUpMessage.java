package com.smartclinic.followup;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Document("followup_messages")
@CompoundIndex(name = "plan_time", def = "{'planId': 1, 'createdAt': 1}")
public class FollowUpMessage {
    public enum Sender { PATIENT, BOT, DOCTOR, SYSTEM }
    public enum Kind { CHECK_IN, QUESTION, BOT_ANSWER, FORWARDED, EMERGENCY, DOCTOR_REPLY, SYSTEM }

    @Id
    private String id;
    private String planId;
    private String clinicId;
    private Sender sender;
    private Kind kind;
    private String text;
    /** System/bot messages use keys the client translates; params fill them in. */
    private String key;
    private java.util.Map<String, String> params;
    /** Instruction refs (I1 …) a bot answer is based on. */
    private List<String> citations;
    private String checkInId;
    /** For bot answers: INTERNAL / EXTERNAL / DEMO. */
    private String aiRouting;
    private Instant createdAt;
}
