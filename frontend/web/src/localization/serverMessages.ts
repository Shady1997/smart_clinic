/**
 * Arabic wording for the case-specific explanations the server sends with VALIDATION_FAILED, SCHEDULE_INVALID,
 * APPOINTMENT_STATE and PAYMENT_STATE errors (the server writes them in English).
 * Keys are the exact English text; `{0}`, `{1}` stand for values the server fills in.
 * tests/unit/translations-coverage.test.ts reads the backend source and fails if any message is missing here.
 */
export const arServerMessages: Record<string, string> = {
  // Working hours
  'A block must end after it starts.': 'يجب أن ينتهي وقت الفترة بعد بدايتها. للعمل حتى منتصف الليل اختر 12:00 ص كوقت نهاية، وللعمل بعد منتصف الليل أضِف فترة ثانية في اليوم التالي.',
  'Working blocks on {0} overlap.': 'فترات العمل يوم {0} متداخلة. عدّل الأوقات بحيث لا تتقاطع.',
  'Every block needs a day, start and end.': 'كل فترة تحتاج إلى يوم ووقت بداية ووقت نهاية.',
  'Too many working blocks.': 'عدد فترات العمل كبير جدًا.',
  'Time off needs a valid date range.': 'الإجازة تحتاج إلى فترة تواريخ صحيحة (تاريخ النهاية بعد البداية).',
  'Slot length must be between 5 and 240 minutes.': 'مدة الموعد يجب أن تكون بين 5 و240 دقيقة.',
  'Booking window must be 1–365 days.': 'فترة الحجز المسبق يجب أن تكون بين 1 و365 يومًا.',
  'Minimum notice must be 0–10080 minutes.': 'أقل مدة قبل الحجز يجب أن تكون بين 0 و10080 دقيقة.',
  'Enter a valid consultation fee.': 'أدخل سعر كشف صحيحًا.',
  'Set a consultation fee to require online payment.': 'حدّد سعر الكشف أولًا لتفعيل الدفع الإلكتروني المسبق.',
  'Refund cut-off must be 0–720 hours.': 'مهلة الاسترداد يجب أن تكون بين 0 و720 ساعة.',
  'The online booking discount must be between 0 and 50%.': 'خصم الحجز الإلكتروني يجب أن يكون بين 0 و50%.',

  // Public profiles and clinic page
  'Use 3–40 English letters, numbers and dashes for the web address (no dash at the start or end).': 'استخدم من 3 إلى 40 حرفًا إنجليزيًا أو أرقامًا أو شرطات لعنوان الصفحة (بدون شرطة في البداية أو النهاية).',
  'Years of experience must be between 0 and 70.': 'سنوات الخبرة يجب أن تكون بين 0 و70.',
  'Enter a valid email address.': 'أدخل بريدًا إلكترونيًا صحيحًا.',
  'The map link must start with https://': 'يجب أن يبدأ رابط الخريطة بـ https://',
  'Some text is too long. Shorten it and try again.': 'بعض النصوص طويلة جدًا. اختصرها وحاول مرة أخرى.',
  'Enter a valid phone number, e.g. +201001234567.': 'أدخل رقم هاتف صحيحًا، مثل ‎+201001234567.',
  'The list is too long. Remove some items.': 'القائمة طويلة جدًا. احذف بعض العناصر.',
  'Choose a specialty from the list.': 'اختر التخصص من القائمة.',
  'Choose up to 10 specialties.': 'اختر 10 تخصصات على الأكثر.',

  // Cash desk and reports
  "That isn't an IP address.": 'هذا ليس عنوان IP صحيحًا.',
  "A company with this name already exists.": "توجد شركة بهذا الاسم بالفعل.",
  "A result can have up to 60 values.": "يمكن أن تحتوي النتيجة على 60 قيمة كحد أقصى.",
  "A set can have up to 20 medicines.": "يمكن أن تحتوي المجموعة على 20 دواءً كحد أقصى.",
  "A set with this name already exists.": "توجد مجموعة بهذا الاسم بالفعل.",
  "Add 1 to 30 services to the claim.": "أضف من خدمة إلى 30 خدمة في المطالبة.",
  "Add at least one medicine to the set.": "أضف دواءً واحدًا على الأقل للمجموعة.",
  "An item with this name already exists.": "يوجد صنف بهذا الاسم بالفعل.",
  "Choose the insurance company.": "اختر شركة التأمين.",
  "Choose the patient's insurance coverage.": "اختر تأمين المريض.",
  "Choose the patient.": "اختر المريض.",
  "Each medicine in the set needs a name.": "كل دواء في المجموعة يحتاج إلى اسم.",
  "Each service needs a description.": "كل خدمة تحتاج إلى وصف.",
  "Each service needs an amount above zero.": "كل خدمة تحتاج إلى مبلغ أكبر من صفر.",
  "Enter how many units arrived.": "أدخل عدد الوحدات المستلمة.",
  "Enter how many units to give out.": "أدخل عدد الوحدات المراد صرفها.",
  "Enter the approved amount (more than zero and less than the claimed amount).": "أدخل المبلغ الموافق عليه (أكبر من صفر وأقل من المبلغ المطلوب).",
  "Enter the company name (up to 120 characters).": "أدخل اسم الشركة (حتى 120 حرفًا).",
  "Enter the item name (up to 120 characters).": "أدخل اسم الصنف (حتى 120 حرفًا).",
  "Enter the member (card) number.": "أدخل رقم العضوية (الكارت).",
  "Enter the number of units to add or remove.": "أدخل عدد الوحدات المراد إضافتها أو خصمها.",
  "Enter the result or at least one value.": "أدخل النتيجة أو قيمة واحدة على الأقل.",
  "Give the reason the company gave.": "اذكر السبب الذي قدّمته الشركة.",
  "Give the set a name of up to 80 characters.": "اكتب اسمًا للمجموعة حتى 80 حرفًا.",
  "Record or type more of the conversation first.": "سجّل أو اكتب جزءًا أكبر من المحادثة أولًا.",
  "The conversation is too long for one note. Keep it under 30,000 characters.": "المحادثة أطول من أن تُلخّص في مسودة واحدة. اجعلها أقل من 30,000 حرف.",
  "The end date must be after the start date.": "يجب أن يكون تاريخ الانتهاء بعد تاريخ البداية.",
  "The low end of a reference range must be below the high end.": "يجب أن يكون الحد الأدنى للمعدل الطبيعي أقل من الحد الأعلى.",
  "The paid amount must be more than zero and not above the approved amount.": "يجب أن يكون المبلغ المدفوع أكبر من صفر ولا يزيد عن المبلغ الموافق عليه.",
  "The price can't be negative.": "لا يمكن أن يكون السعر سالبًا.",
  "The reorder level must be between 0 and 100,000.": "يجب أن يكون حد التنبيه بين 0 و100,000.",
  "The scribe works on visits that are still open (draft).": "يعمل الكاتب الذكي على الكشوفات المفتوحة (المسودات) فقط.",
  "The service date is outside the coverage period.": "تاريخ الخدمة خارج فترة التغطية.",
  "The share the company pays must be between 0 and 100%.": "يجب أن تكون نسبة تحمّل الشركة بين 0 و100%.",
  "This batch has already expired.": "هذه التشغيلة منتهية الصلاحية بالفعل.",
  "This claim can't move to that status from where it is now.": "لا يمكن نقل هذه المطالبة إلى تلك الحالة من حالتها الحالية.",
  "This clinic already has the most saved sets allowed. Delete one first.": "وصلت العيادة للحد الأقصى من المجموعات المحفوظة. احذف واحدة أولًا.",
  "This coverage isn't active.": "هذا التأمين غير نشط.",
  "Not enough in stock. Usable now: {0}.": "الكمية غير كافية. المتاح الآن: {0}.",
  "You can't remove more than is in stock ({0}).": "لا يمكن خصم أكثر من الموجود في المخزون ({0}).",
  "Only the person who made this set or a clinic admin can change it.": "يمكن تعديل هذه المجموعة فقط بواسطة من أنشأها أو مدير العيادة.",
  "Points can only be used on a payment from a patient.": 'يمكن استخدام النقاط فقط في دفعة من مريض.',
  "This clinic doesn't have a points program.": 'هذه العيادة ليس لديها برنامج نقاط.',
  "Not enough points.": 'النقاط غير كافية.',
  "Use at least the smallest number of points the clinic allows.": 'استخدم على الأقل أقل عدد نقاط تسمح به العيادة.',
  "Unknown call message.": 'رسالة مكالمة غير معروفة.',
  "The call message is too large.": 'رسالة المكالمة كبيرة جداً.',
  "Choose a position from the list.": 'اختر الدرجة من القائمة.',
  "Choose at least one clinic.": 'اختر عيادة واحدة على الأقل.',
  "Choose how patients earn points: per visit, per amount paid, or both.": 'اختر كيف يكسب المرضى النقاط: لكل كشف، أو حسب المبلغ المدفوع، أو الاثنين.',
  "Enter the number of points to add or remove.": 'أدخل عدد النقاط المراد إضافتها أو خصمها.',
  "Enter what one point is worth.": 'أدخل قيمة النقطة الواحدة.',
  "Give a reason.": 'اذكر السبب.',
  "Points can be used at the clinic only.": 'يمكن استخدام النقاط في العيادة فقط.',
  "Points can expire after 0 to 120 months (0 = never).": 'يمكن أن تنتهي صلاحية النقاط بعد 0 إلى 120 شهراً (0 = لا تنتهي).',
  "Points per visit must be between 0 and 10,000.": 'يجب أن تكون نقاط الكشف بين 0 و10,000.',
  "The amount per point can't be negative.": 'لا يمكن أن يكون المبلغ لكل نقطة سالباً.',
  "The largest discount must be between 1 and 90%.": 'يجب أن يكون أقصى خصم بين 1 و90%.',
  "The smallest number of points to use must be at least 1.": 'يجب أن يكون أقل عدد نقاط للاستخدام 1 على الأقل.',
  'Choose the entry type.': 'اختر نوع القيد.',
  'Enter an amount greater than zero.': 'أدخل مبلغًا أكبر من صفر.',
  'Choose how the money was paid.': 'اختر طريقة الدفع.',
  'Choose a category from the list.': 'اختر البند من القائمة.',
  'Describe the expense.': 'اكتب وصفًا للمصروف.',
  'This appointment has already been paid at the desk. Void the old receipt first if it was wrong.': 'تم تحصيل هذا الموعد بالفعل في الخزنة. ألغِ الإيصال القديم أولًا إذا كان خطأ.',
  'Give a reason for voiding.': 'اكتب سبب الإلغاء.',
  "You can't close a day that hasn't started yet.": 'لا يمكن إغلاق يوم لم يبدأ بعد.',
  'Enter the cash you counted.': 'أدخل مبلغ النقدية الذي عددته.',
  'Too many appointments in one request.': 'عدد المواعيد كبير جدًا في طلب واحد.',
  'The start date must be on or before the end date.': 'يجب أن يكون تاريخ البداية قبل تاريخ النهاية أو مساويًا له.',
  'Choose a period of one year or less.': 'اختر فترة لا تزيد عن سنة.',

  // Appointments
  'Only booked appointments can be rescheduled.': 'يمكن تغيير موعد الحجوزات المؤكدة فقط.',
  "This appointment can't be cancelled.": 'لا يمكن إلغاء هذا الموعد.',
  'Only booked appointments can be checked in.': 'يمكن تسجيل حضور الحجوزات المؤكدة فقط.',
  'Only booked appointments can be marked as no-show.': 'يمكن تسجيل عدم الحضور للحجوزات المؤكدة فقط.',
  "The appointment time hasn't come yet.": 'لم يحِن موعد هذا الحجز بعد.',
  'A visit can only be started from a booked or checked-in appointment.': 'يمكن بدء الزيارة من حجز مؤكد أو بعد تسجيل الحضور فقط.',
  'Only upcoming booked appointments can be cancelled online.': 'يمكن إلغاء المواعيد القادمة المؤكدة فقط عبر الإنترنت.',
  'Choose a range of up to 31 days.': 'اختر فترة لا تزيد عن 31 يومًا.',
  'Choose a range of up to {0} days.': 'اختر فترة لا تزيد عن {0} يومًا.',

  // Payments and subscriptions
  'Only paid payments can be refunded.': 'يمكن استرداد المدفوعات المكتملة فقط.',
  'This payment changed meanwhile. Reload and try again.': 'تغيّرت حالة هذه الدفعة في الأثناء. أعد تحميل الصفحة وحاول مرة أخرى.',
  'Not a sandbox payment.': 'هذه ليست دفعة تجريبية.',
  'This payment has expired. Please book again.': 'انتهت صلاحية هذه الدفعة. احجز مرة أخرى من فضلك.',
  'Amount must be positive.': 'يجب أن يكون المبلغ أكبر من صفر.',
  'Refund amount must be between 1 and the remaining paid amount.': 'مبلغ الاسترداد يجب أن يكون بين 1 والمبلغ المدفوع المتبقي.',
  'Enter a valid price.': 'أدخل سعرًا صحيحًا.',
  'Choose an available plan.': 'اختر باقة متاحة.',
  'This organization already has a paid plan.': 'هذه المؤسسة لديها باقة مدفوعة بالفعل.',
  "This plan isn't sold with that billing cycle.": 'هذه الباقة غير متاحة بدورة الفوترة هذه.',
  'Only an active paid subscription can be cancelled or resumed.': 'يمكن إلغاء أو استئناف الاشتراك المدفوع النشط فقط.',
  'This country is not supported yet.': 'هذه الدولة غير مدعومة بعد.',
  'Extend by 1–90 days.': 'مدّد من 1 إلى 90 يومًا.',

  // Patients, consent and profile
  'Create your profile first.': 'أنشئ ملفك أولًا.',
  'Complete your profile before connecting to a clinic.': 'أكمل ملفك قبل الربط بعيادة.',
  'The patient needs to complete their profile first.': 'يجب على المريض إكمال ملفه أولًا.',
  "Clinic connection is created by the patient's share code.": 'يتم الربط بالعيادة عن طريق رمز المشاركة الخاص بالمريض.',
  "This consent can't be granted here.": 'لا يمكن منح هذه الموافقة من هنا.',
  'Staff can record written or verbal consent only.': 'يمكن للفريق تسجيل الموافقة المكتوبة أو الشفهية فقط.',
  'Staff can record written or verbal withdrawal only.': 'يمكن للفريق تسجيل سحب الموافقة المكتوب أو الشفهي فقط.',
  'The date of birth does not match the national ID.': 'تاريخ الميلاد لا يطابق الرقم القومي.',
  "Visit doesn't belong to this patient.": 'هذه الزيارة لا تخص هذا المريض.',
  'Agree to share your profile with this clinic to book.': 'وافق على مشاركة ملفك مع هذه العيادة لإتمام الحجز.',
  'This account type cannot self-register.': 'لا يمكن التسجيل الذاتي بهذا النوع من الحسابات.',
  'This person still owns an organization. Ownership must be transferred first.': 'هذا الشخص ما زال مالكًا لمؤسسة. يجب نقل الملكية أولًا.',

  // Clinical records
  'Add the chief complaint before finalizing.': 'أضِف الشكوى الرئيسية قبل اعتماد الزيارة.',
  'Add an assessment or at least one diagnosis before finalizing.': 'أضِف التقييم أو تشخيصًا واحدًا على الأقل قبل الاعتماد.',
  'Give a reason for the amendment.': 'اذكر سبب التعديل.',
  'Entries marked as errors cannot be edited. Add a new entry instead.': 'لا يمكن تعديل الإدخالات المعلَّمة كخطأ. أضِف إدخالًا جديدًا بدلًا منها.',
  'This entry is already marked as an error.': 'هذا الإدخال معلَّم كخطأ بالفعل.',
  'Clear the specialty fields before switching templates.': 'امسح حقول التخصص قبل تغيير النموذج.',
  'This record was changed by someone else. Reload and try again.': 'قام شخص آخر بتعديل هذا السجل. أعد تحميل الصفحة وحاول مرة أخرى.',
  'Nothing was changed.': 'لم يتم تغيير أي شيء.',

  // Prescriptions
  'A prescription can have up to {0} items.': 'يمكن أن تحتوي الروشتة على {0} دواء كحد أقصى.',
  'Each item needs a medicine.': 'كل بند يحتاج إلى اختيار دواء.',
  'Give a reason for cancelling a finalized prescription.': 'اذكر سبب إلغاء الروشتة المعتمدة.',

  // AI
  'Suggestions need a visit.': 'الاقتراحات تحتاج إلى زيارة.',
  "This suggestion isn't linked to a visit.": 'هذا الاقتراح غير مرتبط بزيارة.',
  'This item has already been reviewed.': 'تمت مراجعة هذا البند بالفعل.',

  // Follow-ups and chat
  'This visit already has an active follow-up.': 'هذه الزيارة لديها متابعة نشطة بالفعل.',
  'Choose 1–10 check-in days between day 1 and day 90.': 'اختر من 1 إلى 10 أيام متابعة بين اليوم 1 واليوم 90.',
  'Choose an end date between tomorrow and two years from now.': 'اختر تاريخ انتهاء بين الغد وعامين من الآن.',
  'Write the instructions the patient should follow.': 'اكتب التعليمات التي يجب أن يتبعها المريض.',
  'Instructions can be up to 5000 characters.': 'التعليمات يجب ألا تزيد عن 5000 حرف.',
  'You already answered this check-in.': 'لقد أجبت على هذه المتابعة بالفعل.',
  'Unknown question: {0}': 'سؤال غير معروف: {0}',
  'Your note can be up to 2000 characters.': 'ملاحظتك يجب ألا تزيد عن 2000 حرف.',
  'Already resolved.': 'تم حلّها بالفعل.',
  'Add a note (at least 5 characters).': 'أضِف ملاحظة (5 أحرف على الأقل).',
  'Write a message.': 'اكتب رسالة.',
  'Write a message (up to 4000 characters).': 'اكتب رسالة (حتى 4000 حرف).',
  'Messages can be up to 4000 characters.': 'الرسالة يجب ألا تزيد عن 4000 حرف.',
  'Write a question (up to 1000 characters).': 'اكتب سؤالًا (حتى 1000 حرف).',
  'Describe your question to the doctor.': 'اكتب سؤالك للطبيب.',
  'Expected reply time must be 5–2880 minutes.': 'وقت الرد المتوقع يجب أن يكون بين 5 و2880 دقيقة.',
  'Session length must be 1–168 hours.': 'مدة الجلسة يجب أن تكون بين 1 و168 ساعة.',

  // Staff, roles and admin
  'Choose at least one role.': 'اختر دورًا واحدًا على الأقل.',
  'Choose at least one permission.': 'اختر صلاحية واحدة على الأقل.',
  'Unknown role: {0}': 'دور غير معروف: {0}',
  'Role not found.': 'الدور غير موجود.',
  'Member not found.': 'العضو غير موجود.',
  '{0} cannot be part of a clinic role.': 'لا يمكن إضافة الصلاحية {0} إلى دور في العيادة.',
  '{0} is reserved for doctors.': 'الصلاحية {0} مخصصة للأطباء فقط.',
  'Give a reason (at least 5 characters). It\'s kept in the audit log.': 'اذكر السبب (5 أحرف على الأقل). سيُحفظ في سجل التدقيق.',
  'Keep the reason under 500 characters.': 'يجب ألا يزيد السبب عن 500 حرف.',
  'Some staff members still have this role. Change their roles first.': 'بعض أعضاء الفريق ما زال لديهم هذا الدور. غيّر أدوارهم أولًا.',
  'Only failed jobs can be retried.': 'يمكن إعادة تشغيل المهام الفاشلة فقط.',
  'Only failed jobs can be dismissed.': 'يمكن تجاهل المهام الفاشلة فقط.',
  'This request has already been handled.': 'تمت معالجة هذا الطلب بالفعل.',
  'Choose one of the listed products.': 'اختر أحد المنتجات المعروضة.',

  // Generic request problems
  'Some fields are invalid.': 'بعض الحقول غير صحيحة. راجعها وحاول مرة أخرى.',
  'Request body is malformed.': 'تعذّرت قراءة البيانات المرسلة. أعد تحميل الصفحة وحاول مرة أخرى.',
  'Some request parameters are missing or invalid.': 'بعض البيانات المطلوبة ناقصة أو غير صحيحة.',
};

const compiled = Object.entries(arServerMessages).map(([en, ar]) => {
  const re = new RegExp('^' + en.replace(/[.*+?^${}()|[\]\\]/g, '\\$&').replace(/\\\{(\d+)\\\}/g, '(.+?)') + '$');
  return { re, ar };
});

/**
 * Arabic version of a server explanation, or null when there is none (the caller then shows a general message).
 * `translateValue` turns values the server filled in (e.g. "MONDAY") into words in the reader's language.
 */
export function arabicServerMessage(message: string, translateValue: (v: string) => string = (v) => v): string | null {
  if (arServerMessages[message]) return arServerMessages[message];
  for (const { re, ar } of compiled) {
    const m = message.match(re);
    if (m) return ar.replace(/\{(\d+)\}/g, (_, i: string) => translateValue(m[Number(i) + 1] ?? ''));
  }
  return null;
}
