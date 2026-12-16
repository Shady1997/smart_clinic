package com.smartclinic.intake;

import java.util.ArrayList;
import java.util.List;

/** The built-in "General medical history" form (Arabic and English), a starting point clinics edit. */
final class StarterForm {
    private StarterForm() {}

    static List<IntakeField> fields() {
        List<IntakeField> f = new ArrayList<>();
        f.add(field("reason", "What is the main reason for your visit?", "ما سبب زيارتك الرئيسي؟", IntakeField.Type.LONG_TEXT, true));
        f.add(field("allergies", "Do you have any allergies (medicines, food)?", "هل لديك حساسية (أدوية، أطعمة)؟", IntakeField.Type.TEXT, false));
        f.add(field("medicines", "Which medicines do you take now?", "ما الأدوية التي تتناولها حاليًا؟", IntakeField.Type.LONG_TEXT, false));
        IntakeField conditions = field("conditions", "Do you have any of these?", "هل تعاني من أي مما يلي؟", IntakeField.Type.MULTI_CHOICE, false);
        conditions.setOptions(List.of("Diabetes", "High blood pressure", "Heart disease", "Asthma", "Kidney disease", "Liver disease"));
        f.add(conditions);
        f.add(field("surgeries", "Previous operations", "عمليات جراحية سابقة", IntakeField.Type.TEXT, false));
        f.add(field("pregnant", "Are you pregnant or could you be?", "هل أنتِ حامل أو قد تكونين حاملًا؟", IntakeField.Type.YES_NO, false));
        f.add(field("smoker", "Do you smoke?", "هل تدخن؟", IntakeField.Type.YES_NO, false));
        IntakeField consent = field("consent", "I agree that the clinic stores these answers in my medical record.",
                "أوافق على حفظ العيادة لهذه الإجابات في ملفي الطبي.", IntakeField.Type.CONSENT, true);
        f.add(consent);
        return f;
    }

    private static IntakeField field(String key, String en, String ar, IntakeField.Type type, boolean required) {
        IntakeField x = new IntakeField();
        x.setKey(key);
        x.setLabel(en);
        x.setLabelAr(ar);
        x.setType(type);
        x.setRequired(required);
        return x;
    }
}
