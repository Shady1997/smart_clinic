package com.smartclinic.authorization;

/** ORGANIZATION permissions need X-Organization-Id; CLINIC permissions also need X-Clinic-Id. */
public enum PermissionScope { ORGANIZATION, CLINIC }
