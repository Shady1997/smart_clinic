package com.smartclinic.inventory.purchasing;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** A company the organization buys medicines and supplies from (shared by its clinics). */
@Getter
@Setter
@Document("suppliers")
@CompoundIndex(name = "org_name", def = "{'organizationId': 1, 'name': 1}")
public class Supplier extends BaseDocument {
    private String organizationId;
    private String name;
    private String contactName;
    private String phone;
    private String email;
    private String taxId;
    private String address;
    private String note;
    private boolean archived;
}
