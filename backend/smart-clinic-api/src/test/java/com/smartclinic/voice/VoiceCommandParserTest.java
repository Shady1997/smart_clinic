package com.smartclinic.voice;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VoiceCommandParserTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

    private static List<VoiceCommand> parse(String s) { return VoiceCommandParser.parse(s, TODAY).commands(); }

    @Test
    void egyptianArabicHoursAndDayOff() {
        var c = parse("من السبت للخميس من 5 لـ 10 بالليل والجمعة إجازة");
        assertThat(c).hasSize(2);
        assertThat(c.get(0).kind()).isEqualTo(VoiceCommand.Kind.SET_HOURS);
        assertThat(c.get(0).days()).containsExactly("SATURDAY", "SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY");
        assertThat(c.get(0).start()).isEqualTo("17:00");
        assertThat(c.get(0).end()).isEqualTo("22:00");
        assertThat(c.get(1).kind()).isEqualTo(VoiceCommand.Kind.DAYS_OFF);
        assertThat(c.get(1).days()).containsExactly("FRIDAY");
    }

    @Test
    void morningAndNoonMarkersArabicDigitsAndExceptions() {
        var a = parse("اشتغل يوم الاثنين والأربعاء من الساعة 10 الصبح للساعة 2 الضهر").get(0);
        assertThat(a.days()).containsExactly("MONDAY", "WEDNESDAY");
        assertThat(a.start()).isEqualTo("10:00");
        assertThat(a.end()).isEqualTo("14:00");
        var b = parse("كل يوم ما عدا الجمعة من ٩ صباحاً إلى ٥ مساءً");
        assertThat(b.get(0).days()).doesNotContain("FRIDAY").hasSize(6);
        assertThat(b.get(0).start()).isEqualTo("09:00");
        assertThat(b.get(0).end()).isEqualTo("17:00");
        assertThat(b.get(1).days()).containsExactly("FRIDAY");
        var half = parse("من الأحد للخميس من خمسة ونص لحد عشرة ونص").get(0);
        assertThat(half.start()).isEqualTo("17:30");
        assertThat(half.end()).isEqualTo("22:30");
        var midnight = parse("الثلاثاء من 6 م ل 12 بالليل").get(0);
        assertThat(midnight.end()).isEqualTo("00:00");
    }

    @Test
    void vacations() {
        var r = parse("إجازة من 20 لحد 25 ديسمبر").get(0);
        assertThat(r.kind()).isEqualTo(VoiceCommand.Kind.TIME_OFF);
        assertThat(r.from()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(r.to()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(parse("اجازة يوم 1/1").get(0).from()).isEqualTo(LocalDate.of(2027, 1, 1)); // already passed this year
        assertThat(parse("انا اجازة بكرة").get(0).from()).isEqualTo(TODAY.plusDays(1));
        assertThat(parse("vacation from 20 to 25 December").get(0).to()).isEqualTo(LocalDate.of(2026, 12, 25));
    }

    @Test
    void settingsAndAssistants() {
        assertThat(parse("مدة الكشف 20 دقيقة").get(0).minutes()).isEqualTo(20);
        assertThat(parse("سعر الكشف تلتمية جنيه").get(0).amountMajor()).isEqualTo(300);
        assertThat(parse("خصم الحجز أونلاين 10%").get(0).percent()).isEqualTo(10);
        assertThat(parse("وقف الحجز اونلاين").get(0).on()).isFalse();
        var inv = parse("ضيف سكرتيرة sara at gmail dot com").get(0);
        assertThat(inv.email()).isEqualTo("sara@gmail.com");
        assertThat(inv.role()).isEqualTo("RECEPTIONIST");
        assertThat(parse("اضف مساعد ahmed.ali@example.com").get(0).role()).isEqualTo("MEDICAL_ASSISTANT");
    }

    @Test
    void englishSentencesAndUnknownText() {
        var c = parse("Sunday to Thursday 9am to 5pm, Friday and Saturday off");
        assertThat(c.get(0).days()).containsExactly("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY");
        assertThat(c.get(1).days()).containsExactlyInAnyOrder("FRIDAY", "SATURDAY");
        var s = parse("slot 15 minutes. fee 250. online discount 5 percent");
        assertThat(s).extracting(VoiceCommand::kind).containsExactly(VoiceCommand.Kind.SLOT_MINUTES, VoiceCommand.Kind.FEE, VoiceCommand.Kind.ONLINE_DISCOUNT);
        var unknown = VoiceCommandParser.parse("اهلا كيف حالك", TODAY);
        assertThat(unknown.commands()).isEmpty();
        assertThat(unknown.notUnderstood()).hasSize(1);
    }
}
