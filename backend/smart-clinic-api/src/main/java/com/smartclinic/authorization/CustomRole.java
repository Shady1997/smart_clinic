package com.smartclinic.authorization;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Set;

/** Organization-defined clinic role. Referenced from memberships as "custom:{id}". */
@Getter
@Setter
@Document("roles")
@CompoundIndex(name = "org_clinic_name", def = "{'organizationId': 1, 'clinicId': 1, 'name': 1}", unique = true)
public class CustomRole extends BaseDocument {
    public static final String PREFIX = "custom:";
    private String organizationId;
    /** Null means usable in every clinic of the organization. */
    private String clinicId;
    private String name;
    private String description;
    private Set<Permission> permissions;
    private boolean active = true;

    public String code() { return PREFIX + getId(); }
}
