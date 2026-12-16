package com.smartclinic.intake;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** One question on an intake form. */
@Getter
@Setter
public class IntakeField {
    public enum Type { TEXT, LONG_TEXT, NUMBER, DATE, YES_NO, CHOICE, MULTI_CHOICE, CONSENT }
    private String key;
    private String label;
    private String labelAr;
    private Type type = Type.TEXT;
    private boolean required;
    private List<String> options = new ArrayList<>();
    /** For CONSENT: the text the patient agrees to. */
    private String help;
}
