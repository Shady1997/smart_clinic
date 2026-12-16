package com.smartclinic.clinical.labs;

import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.history.AiHistoryServiceAccess;
import com.smartclinic.ai.service.AiSuggestion;
import com.smartclinic.clinical.domain.Diagnosis;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.summary.PatientSummaryAccess;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SummaryAndAiHistoryTest {
    @Test
    void agesReadNaturally() {
        LocalDate today = LocalDate.of(2026, 12, 16);
        assertThat(PatientSummaryAccess.ageText(today.minusYears(40), today)).isEqualTo("40y");
        assertThat(PatientSummaryAccess.ageText(today.minusMonths(30), today)).isEqualTo("30m");
        assertThat(PatientSummaryAccess.ageText(today.minusDays(12), today)).isEqualTo("12d");
    }

    @Test
    void diagnosesBecomeLanesWithChronicConditionsFirst() {
        var v1 = visit("2025-03-01T09:00:00Z", d("E11.9", "Type 2 diabetes"), d(null, "Acute pharyngitis"));
        var v2 = visit("2026-05-01T09:00:00Z", d("e11.9", "T2DM"));
        var h = new HistoryEntry();
        h.setCategory(HistoryCategory.CHRONIC_CONDITION);
        h.setTitle("Hypertension");
        h.setStatus(HistoryEntry.Status.ACTIVE);
        var lanes = PatientSummaryAccess.lanes(List.of(v1, v2), List.of(h));
        assertThat(lanes).hasSize(3);
        assertThat(lanes.getFirst().description()).isEqualTo("Hypertension");
        var diabetes = lanes.stream().filter(l -> "E11.9".equals(l.code())).findFirst().orElseThrow();
        assertThat(diabetes.count()).isEqualTo(2);
        assertThat(diabetes.last()).isEqualTo(Instant.parse("2026-05-01T09:00:00Z"));
    }

    @Test
    void acceptanceRateCountsOnlyDecidedItems() {
        var s = new AiSuggestion();
        s.setTask(AiTask.EXAM_SUGGESTIONS);
        s.setRequestedBy("u1");
        s.setRequestedByName("Dr. Mona");
        s.setStatus(AiSuggestion.Status.REVIEWED);
        s.setItems(List.of(item(AiSuggestion.Item.Decision.ACCEPTED), item(AiSuggestion.Item.Decision.ACCEPTED),
                item(AiSuggestion.Item.Decision.REJECTED), item(AiSuggestion.Item.Decision.PENDING)));
        var h = AiHistoryServiceAccess.summarize(List.of(s));
        assertThat(h.acceptanceRate()).isEqualTo(66.7);
        assertThat(h.pending()).isEqualTo(1);
        assertThat(h.byDoctor().getFirst().label()).isEqualTo("Dr. Mona");
        assertThat(AiHistoryServiceAccess.summarize(List.of()).acceptanceRate()).isNull();
    }

    private static AiSuggestion.Item item(AiSuggestion.Item.Decision d) {
        var i = new AiSuggestion.Item();
        i.setDecision(d);
        return i;
    }

    private static Diagnosis d(String code, String text) {
        var d = new Diagnosis();
        d.setCode(code);
        d.setDescription(text);
        return d;
    }

    private static MedicalVisit visit(String at, Diagnosis... ds) {
        var v = new MedicalVisit();
        v.setId(at);
        v.setVisitDate(Instant.parse(at));
        v.getContent().setDiagnoses(new java.util.ArrayList<>(List.of(ds)));
        return v;
    }
}
