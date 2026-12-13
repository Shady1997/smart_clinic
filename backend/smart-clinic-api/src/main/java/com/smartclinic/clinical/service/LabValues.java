package com.smartclinic.clinical.service;

import com.smartclinic.clinical.domain.ExamOrder.ResultValue;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.List;

/** Cleans structured lab values and flags each against its reference range. */
public final class LabValues {
    static final int MAX = 60;

    private LabValues() {}

    public static List<ResultValue> clean(List<ResultValue> in) {
        if (in == null) return List.of();
        if (in.size() > MAX) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "A result can have up to 60 values.");
        List<ResultValue> out = new ArrayList<>();
        for (ResultValue v : in) {
            if (v == null || v.getName() == null || v.getName().isBlank() || v.getValue() == null || v.getValue().isBlank()) continue;
            v.setName(cut(v.getName(), 80));
            v.setValue(cut(v.getValue(), 40));
            v.setUnit(v.getUnit() == null ? null : cut(v.getUnit(), 20));
            if (v.getRefLow() != null && v.getRefHigh() != null && v.getRefLow() > v.getRefHigh()) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The low end of a reference range must be below the high end.");
            }
            v.setFlag(flag(v));
            out.add(v);
        }
        return out;
    }

    static ResultValue.Flag flag(ResultValue v) {
        Double x = number(v.getValue());
        if (x == null || (v.getRefLow() == null && v.getRefHigh() == null)) return null;
        if (v.getRefLow() != null && x < v.getRefLow()) return ResultValue.Flag.LOW;
        if (v.getRefHigh() != null && x > v.getRefHigh()) return ResultValue.Flag.HIGH;
        return ResultValue.Flag.NORMAL;
    }

    /** Numbers typed with Arabic digits or a decimal comma are understood too. */
    static Double number(String s) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder();
        for (char c : s.trim().toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + (c - '٠')));
            else if (c == '٫' || c == ',') b.append('.');
            else b.append(c);
        }
        try {
            return Double.parseDouble(b.toString().replaceAll("^[<>≤≥=\\s]+", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String summary(List<ResultValue> values) {
        List<String> lines = new ArrayList<>();
        for (ResultValue v : values) {
            String flag = v.getFlag() == ResultValue.Flag.HIGH ? " (H)" : v.getFlag() == ResultValue.Flag.LOW ? " (L)" : "";
            lines.add(v.getName() + ": " + v.getValue() + (v.getUnit() == null || v.getUnit().isBlank() ? "" : " " + v.getUnit()) + flag);
        }
        return String.join("\n", lines);
    }

    private static String cut(String s, int max) {
        s = s.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
