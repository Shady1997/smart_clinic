package com.smartclinic.common.model;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.*;

import java.time.Instant;

/** Global document conventions (blueprint 4.2). @Version gives optimistic concurrency on every write. */
@Getter
@Setter
public abstract class BaseDocument {
    @Id
    private String id;
    private int schemaVersion = 1;
    @CreatedDate
    private Instant createdAt;
    @LastModifiedDate
    private Instant updatedAt;
    @CreatedBy
    private String createdBy;
    @LastModifiedBy
    private String updatedBy;
    @Version
    private Long version;
}
