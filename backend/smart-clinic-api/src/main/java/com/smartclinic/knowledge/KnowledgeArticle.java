package com.smartclinic.knowledge;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * A page in the clinic's knowledge base: how-tos and policies for staff, or questions and answers for patients
 * (shown on the clinic website and used by the website assistant). Never medical advice for a specific patient.
 */
@Getter
@Setter
@Document("knowledge_articles")
@CompoundIndex(name = "org_clinic", def = "{'organizationId': 1, 'clinicId': 1, 'audience': 1}")
public class KnowledgeArticle extends BaseDocument {
    public enum Audience { STAFF, PATIENTS }

    private String organizationId;
    /** Empty: every clinic of the organization. */
    private String clinicId;
    private Audience audience = Audience.STAFF;
    private String title;
    private String body;
    private List<String> tags = new ArrayList<>();
    private boolean published = true;
    private int sortOrder;
    private String updatedByName;
}
