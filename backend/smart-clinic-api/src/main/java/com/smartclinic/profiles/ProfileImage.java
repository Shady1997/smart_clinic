package com.smartclinic.profiles;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A photo a doctor or clinic chose to show patients (doctor photo, clinic logo, clinic photo). Unlike medical
 * documents these are public by design: served without sign-in by an unguessable random id. Never used for
 * patient files. Images no longer used by a profile's draft or published version are deleted.
 */
@Getter
@Setter
@Document("profile_images")
@CompoundIndex(name = "owner", def = "{'ownerType': 1, 'ownerId': 1}")
public class ProfileImage {
    public enum OwnerType { DOCTOR, CLINIC }

    @Id
    private String id;
    private OwnerType ownerType;
    private String ownerId;
    private String storageKey;
    private String contentType;
    private long sizeBytes;
    @CreatedDate
    private Instant createdAt;
}
