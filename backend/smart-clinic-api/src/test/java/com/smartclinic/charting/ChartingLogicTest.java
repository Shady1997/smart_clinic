package com.smartclinic.charting;

import com.smartclinic.charting.GrowthReference.Indicator;
import com.smartclinic.charting.GrowthReference.Sex;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ChartingLogicTest {
    final GrowthReference ref = new GrowthReference();

    @Test
    void theMedianIsTheFiftiethPercentile() {
        assertThat(ref.zScore(Indicator.WFA, Sex.BOYS, 0, 3.3464)).isEqualTo(0.0);
        assertThat(GrowthReference.percentile(0)).isEqualTo(50.0);
        assertThat(GrowthReference.percentile(1.881)).isCloseTo(97.0, within(0.2));
        assertThat(GrowthReference.percentile(-1.881)).isCloseTo(3.0, within(0.2));
    }

    @Test
    void curvesAndZScoresAgree() {
        double v = ref.valueAt(Indicator.LHFA, Sex.GIRLS, 12, 2);
        assertThat(ref.zScore(Indicator.LHFA, Sex.GIRLS, 12, v)).isCloseTo(2.0, within(0.02));
        assertThat(ref.valueAt(Indicator.HCFA, Sex.BOYS, 61, 0)).isNull(); // the standards end at 5 years
        assertThat(ref.at(Indicator.WFA, Sex.GIRLS, 15).m()).isBetween(8.9481, 10.2315); // interpolated
    }

    @Test
    void officialWhoTablesAreReadWithDaysOrMonths() {
        var rows = GrowthReference.parse(List.of("Day\tL\tM\tS\tSD3neg", "0\t0.3487\t3.3464\t0.14602\t2.1", "30.4375\t0.2297\t4.4709\t0.13395\t2.9", "footer"));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(1).month()).isCloseTo(1.0, within(1e-9));
        assertThat(GrowthReference.parse(List.of("Month,L,M,S", "12,1,75.7488,0.03137")).getFirst().m()).isEqualTo(75.7488);
    }

    @Test
    void toothNumbersFollowFdi() {
        assertThat(DentalService.validTooth("11")).isTrue();
        assertThat(DentalService.validTooth("48")).isTrue();
        assertThat(DentalService.validTooth("85")).isTrue();
        assertThat(DentalService.validTooth("86")).isFalse();
        assertThat(DentalService.validTooth("19")).isFalse();
        assertThat(DentalService.validTooth("90")).isFalse();
        assertThat(DentalService.validTooth(null)).isFalse();
    }

    @Test
    void vaccineDosesAreDoneDueOrOverdue() {
        LocalDate today = LocalDate.of(2026, 6, 1), dob = today.minusDays(130);
        var s = VaccineService.starter();
        var given = new Vaccination();
        given.setCode("BCG");
        given.setDoseNumber(1);
        given.setStatus(Vaccination.Status.GIVEN);
        var refused = new Vaccination();
        refused.setCode("ROTA");
        refused.setDoseNumber(1);
        refused.setStatus(Vaccination.Status.REFUSED);
        var due = VaccineService.due(s, List.of(given, refused), dob, today);
        assertThat(find(due, "BCG", 1).state()).isEqualTo(VaccineService.DueState.DONE);
        assertThat(find(due, "ROTA", 1).state()).isEqualTo(VaccineService.DueState.DECLINED);
        assertThat(find(due, "HEPB", 1).state()).isEqualTo(VaccineService.DueState.OVERDUE);
        assertThat(find(due, "PENTA", 2).state()).isEqualTo(VaccineService.DueState.DUE);      // 120 days, 10 days late: within the grace period
        assertThat(find(due, "PENTA", 3).state()).isEqualTo(VaccineService.DueState.UPCOMING); // 180 days
        assertThat(find(due, "MMR", 1).dueOn()).isEqualTo(dob.plusDays(365));
        assertThat(VaccineService.due(s, List.of(), null, today).getFirst().state()).isEqualTo(VaccineService.DueState.UPCOMING);
    }

    private static VaccineService.DueDose find(List<VaccineService.DueDose> list, String code, int dose) {
        return list.stream().filter(d -> d.code().equals(code) && d.doseNumber() == dose).findFirst().orElseThrow();
    }
}
