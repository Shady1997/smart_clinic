package com.smartclinic.intake;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/** A clinic's intake form: medical history and consent questions the patient answers on the phone before the visit. */
@Getter
@Setter
@Document("intake_templates")
public class IntakeTemplate extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String name;
    private boolean active = true;
    private List<IntakeField> fields = new ArrayList<>();
}
