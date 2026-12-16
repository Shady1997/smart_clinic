package com.smartclinic.automation;

import com.smartclinic.messaging.PatientMessenger.Channel;

import java.util.LinkedHashSet;
import java.util.List;

/** The starter automations from the plan. Added paused; the clinic reviews the wording and switches them on. */
final class RecommendedRules {
    private RecommendedRules() {}

    static List<AutomationService.RuleInput> all(boolean ar) {
        return List.of(
                new AutomationService.RuleInput(ar ? "متابعة عدم الحضور" : "No-show follow-up", AutomationTrigger.APPOINTMENT_NO_SHOW, false, null, null, null, List.of(
                        message(30, ar ? "مرحبًا {firstName}، افتقدناك اليوم في {clinic}. يسعدنا تحديد موعد جديد لك في الوقت المناسب: {link}"
                                : "Hello {firstName}, we missed you today at {clinic}. We'd be glad to book a new time that suits you: {link}"),
                        task(24 * 60, ar ? "الاتصال بالمريض الذي لم يحضر لتحديد موعد جديد" : "Call the patient who didn't come to book a new time"))),
                new AutomationService.RuleInput(ar ? "استبيان الرضا بعد الزيارة" : "Satisfaction survey after the visit", AutomationTrigger.APPOINTMENT_COMPLETED, false, null, null, null, List.of(
                        survey(120))),
                new AutomationService.RuleInput(ar ? "تذكير بفاتورة متأخرة" : "Overdue invoice reminder", AutomationTrigger.INVOICE_OVERDUE, false, 3, null, null, List.of(
                        message(0, ar ? "مرحبًا {firstName}، نذكّرك بوجود مبلغ مستحق لدى {clinic}. يمكنك السداد في زيارتك القادمة أو التواصل معنا."
                                : "Hello {firstName}, a friendly reminder that there is an amount due at {clinic}. You can pay at your next visit or contact us."))),
                new AutomationService.RuleInput(ar ? "تهنئة عيد الميلاد" : "Birthday greeting", AutomationTrigger.PATIENT_BIRTHDAY, false, null, null, null, List.of(
                        message(0, ar ? "كل عام وأنت بخير يا {firstName}! تتمنى لك {clinic} عامًا مليئًا بالصحة."
                                : "Happy birthday, {firstName}! Everyone at {clinic} wishes you a healthy year."))),
                new AutomationService.RuleInput(ar ? "دعوة للمتابعة بعد 6 أشهر" : "Recall after 6 months", AutomationTrigger.NO_VISIT_FOR_DAYS, false, 180, null, null, List.of(
                        message(0, ar ? "مرحبًا {firstName}، مرّت 6 أشهر على آخر زيارة لك في {clinic}. هل ترغب في حجز موعد للمتابعة؟ {link}"
                                : "Hello {firstName}, it's been 6 months since your last visit to {clinic}. Would you like to book a check-up? {link}"))));
    }

    private static AutomationRule.Step message(int delay, String text) {
        var s = new AutomationRule.Step();
        s.setDelayMinutes(delay);
        s.setAction(AutomationRule.Action.SEND_MESSAGE);
        s.setChannels(new LinkedHashSet<>(List.of(Channel.IN_APP, Channel.WHATSAPP, Channel.SMS)));
        s.setText(text);
        return s;
    }

    private static AutomationRule.Step task(int delay, String text) {
        var s = new AutomationRule.Step();
        s.setDelayMinutes(delay);
        s.setAction(AutomationRule.Action.CREATE_TASK);
        s.setText(text);
        return s;
    }

    private static AutomationRule.Step survey(int delay) {
        var s = new AutomationRule.Step();
        s.setDelayMinutes(delay);
        s.setAction(AutomationRule.Action.SEND_SURVEY);
        s.setChannels(new LinkedHashSet<>(List.of(Channel.IN_APP, Channel.WHATSAPP, Channel.SMS)));
        return s;
    }
}
