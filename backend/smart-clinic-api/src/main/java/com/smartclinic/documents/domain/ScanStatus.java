package com.smartclinic.documents.domain;

/** NOT_SCANNED means no scanner is configured (development). Infected files are rejected and never stored. */
public enum ScanStatus { NOT_SCANNED, CLEAN }
