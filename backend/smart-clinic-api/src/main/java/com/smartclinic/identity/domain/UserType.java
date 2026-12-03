package com.smartclinic.identity.domain;

/** Primary persona at registration. Actual permissions always come from memberships. */
public enum UserType { DOCTOR, ORGANIZATION_OWNER, STAFF, PATIENT, PLATFORM_ADMIN }
