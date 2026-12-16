package com.smartclinic.imports;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ImportParsingTest {
    @Test
    void csvWithQuotesSemicolonsAndArabicHeaders() throws Exception {
        String csv = "﻿الاسم;الهاتف;تاريخ الميلاد\n\"أحمد; علي\";٠١٠٠١٢٣٤٥٦٧;٢٥/٠٣/٢٠٠١\n;;\n";
        var rows = TableReader.read("x.csv", csv.getBytes(StandardCharsets.UTF_8),
                Map.of("fullName", List.of("الاسم"), "phone", List.of("الهاتف"), "dateOfBirth", List.of("تاريخ الميلاد")));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("fullName", "أحمد; علي").containsEntry("_line", "2");
        assertThat(ImportService.date(rows.get(0).get("dateOfBirth"))).hasToString("2001-03-25");
    }

    @Test
    void timesStatusesAndGenders() {
        assertThat(ImportService.time("2:30 PM")).isEqualTo(LocalTime.of(14, 30));
        assertThat(ImportService.time("٠٩:١٥")).isEqualTo(LocalTime.of(9, 15));
        assertThat(ImportService.time("2:30 م")).isEqualTo(LocalTime.of(14, 30));
        assertThat(ImportService.status("No-show", java.time.LocalDate.now())).hasToString("NO_SHOW");
        assertThat(ImportService.status("whatever", java.time.LocalDate.now())).isNull();
        assertThat(ImportService.gender("أنثى")).hasToString("FEMALE");
    }
}
