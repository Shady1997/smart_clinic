package com.smartclinic.family;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A parent or guardian who manages another patient's appointments from their own app account (e.g. a mother for
 * her children). Set up by the clinic, which checks the relationship; the dependent's medical record stays in the
 * clinic. Per clinic, so another clinic must confirm the relationship itself.
 */
@Getter
@Setter
@Document("guardian_links")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_pair", def = "{'clinicId': 1, 'patientId': 1, 'guardianPatientId': 1}", unique = true),
        @CompoundIndex(name = "guardian_user", def = "{'guardianUserId': 1, 'active': 1}")
})
public class GuardianLink extends BaseDocument {
    public enum Relationship { PARENT, LEGAL_GUARDIAN, SPOUSE, CHILD, SIBLING, CAREGIVER }

    private String organizationId;
    private String clinicId;
    /** The dependent. */
    private String patientId;
    private String patientName;
    /** The guardian's own patient record in this clinic, and their app account. */
    private String guardianPatientId;
    private String guardianName;
    private String guardianUserId;
    private Relationship relationship;
    private boolean active = true;
}
