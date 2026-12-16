package com.smartclinic.platform;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * A feature switch run by the platform team: on or off for everyone, for a share of organizations (the same ones
 * every time), or for named organizations.
 */
@Getter
@Setter
@Document("feature_flags")
public class FeatureFlag extends BaseDocument {
    @Indexed(unique = true)
    private String key;
    private String description;
    private boolean enabled;
    /** 0–100: share of organizations that get it when enabled. */
    private int rolloutPercent = 100;
    private List<String> enabledOrganizations = new ArrayList<>();
    private List<String> disabledOrganizations = new ArrayList<>();
}
