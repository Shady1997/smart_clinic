package com.smartclinic.ai.provider;

/** A rendered prompt. id@version is recorded with every request (blueprint: prompt versioning). */
public record PromptSpec(String id, int version, String system, String user) {
    public String versionTag() { return id + "@" + version; }
}
