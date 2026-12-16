export interface ApiEnvelope<T> {
  success: boolean;
  data: T;
  error?: { code: string; message: string; details?: unknown };
  meta: { requestId?: string };
}

export interface PageResult<T> { items: T[]; page: number; size: number; total: number }

export type UserType = 'DOCTOR' | 'ORGANIZATION_OWNER' | 'STAFF' | 'PATIENT' | 'PLATFORM_ADMIN';

export interface Me {
  id: string; email: string; displayName: string; phone?: string; userType: UserType;
  preferredLanguage: 'ar' | 'en'; emailVerified: boolean; mfaEnabled: boolean; platformAdmin: boolean;
}

export interface OrganizationSettings {
  allowPatientSelfRegistration: boolean; requirePatientVerification: boolean; aiEnabled: boolean;
  allowCrossClinicAccess: boolean; requireMfa: boolean; allowExternalAi?: boolean;
}

export interface Organization {
  id: string; name: string; slug: string; type: 'INDIVIDUAL' | 'MEDICAL_GROUP';
  countryCode: string; defaultCurrency: string; defaultLanguage: string; timezone: string;
  settings?: OrganizationSettings;
}

export interface Clinic {
  id: string; organizationId: string; name: string; code: string; countryCode: string; timezone: string;
  currency: string; specialtyCode?: string;
  address?: { city?: string; area?: string; street?: string };
  contact?: { phone?: string; email?: string };
  listedInDirectory?: boolean; whatsappReminders?: boolean; extraSpecialtyCodes?: string[];
}

export interface Workspace {
  organization: Organization;
  organizationRoles: string[];
  clinics: { clinic: Clinic; roles: string[] }[];
}

export type Permission =
  | 'ORG_SETTINGS_UPDATE' | 'CLINIC_CREATE' | 'ORG_MEMBER_MANAGE' | 'SUBSCRIPTION_MANAGE' | 'AUDIT_VIEW'
  | 'CLINIC_SETTINGS_UPDATE' | 'CLINIC_MEMBER_MANAGE' | 'ASSISTANT_MANAGE' | 'ROLE_MANAGE'
  | 'PATIENT_VIEW' | 'PATIENT_CREATE' | 'PATIENT_UPDATE' | 'PATIENT_EXPORT'
  | 'MEDICAL_HISTORY_VIEW' | 'MEDICAL_HISTORY_CREATE' | 'MEDICAL_HISTORY_UPDATE' | 'VISIT_FINALIZE'
  | 'DOCUMENT_UPLOAD' | 'DOCUMENT_VIEW' | 'DOCUMENT_DOWNLOAD'
  | 'PRESCRIPTION_CREATE' | 'PRESCRIPTION_EDIT' | 'PRESCRIPTION_APPROVE'
  | 'AI_ANALYSIS_REQUEST' | 'AI_ANALYSIS_VIEW' | 'AI_RECOMMENDATION_APPROVE'
  | 'APPOINTMENT_VIEW' | 'APPOINTMENT_CREATE' | 'APPOINTMENT_UPDATE'
  | 'CHAT_VIEW' | 'CHAT_REPLY' | 'CHAT_MUTE' | 'CHAT_BLOCK' | 'PAYMENT_VIEW' | 'PAYMENT_REFUND'
  | 'FOLLOWUP_VIEW' | 'FOLLOWUP_MANAGE' | 'CASH_VIEW' | 'CASH_MANAGE' | 'REPORTS_VIEW'
  | 'INVENTORY_VIEW' | 'INVENTORY_MANAGE' | 'INSURANCE_VIEW' | 'INSURANCE_MANAGE';

export interface TenantContextView {
  organizationId: string; clinicId?: string; countryCode: string;
  permissions: Permission[]; organizationRoles: string[]; clinicRoles: string[];
}

export type Gender = 'MALE' | 'FEMALE' | 'UNSPECIFIED';

export interface Demographics {
  fullName: string; phone?: string; email?: string; city?: string; addressDetails?: string;
  preferredLanguage?: string; emergencyContactName?: string; emergencyContactPhone?: string; whatsappOptIn?: boolean;
}

export interface PatientView {
  id: string; medicalRecordNumber: string; demographics: Demographics; dateOfBirth?: string;
  gender: Gender; nationalIdMasked?: string; linkSource: string; linkedAt: string; version: number; tags?: string[];
}

export interface PatientSummary { id: string; medicalRecordNumber: string; fullName: string; phone?: string; dateOfBirth?: string; tags?: string[] }
export interface DuplicateCandidate { id: string; medicalRecordNumber: string; fullName: string; dateOfBirth?: string }

export interface MemberView {
  membershipId: string; userId: string; displayName?: string; email?: string;
  roles: string[]; status: 'ACTIVE' | 'SUSPENDED' | 'REMOVED'; joinedAt?: string; position?: string;
}
export interface InvitationView { id: string; email: string; roles: string[]; status: string; expiresAt: string; position?: string }
export interface InvitationPreview { organizationName: string; clinicName: string; email: string; roles: string[] }

export interface CountryProfile { code: string; currency: string; defaultTimezone: string; phonePrefix: string }

export interface AuditEvent {
  id: string; occurredAt: string; actorId?: string; action: string; resourceType?: string;
  resourceId?: string; outcome: 'SUCCESS' | 'FAILURE' | 'DENIED';
}

export interface LoginResponse { accessToken?: string; expiresIn?: number; mfaRequired: boolean; mfaToken?: string }
export interface MfaStatus { enabled: boolean; recoveryCodesRemaining: number }
export interface MfaSetup { secret: string; otpauthUri: string }

export type ConsentType = 'CLINIC_CONNECTION' | 'AI_PROCESSING' | 'EXTERNAL_AI_PROCESSING' | 'CROSS_CLINIC_SHARING' | 'COMMUNICATIONS';
export type ConsentMethod = 'PATIENT_PORTAL' | 'SHARE_CODE' | 'IN_CLINIC_WRITTEN' | 'IN_CLINIC_VERBAL';
export interface PatientConsent {
  id: string; type: ConsentType; status: 'GRANTED' | 'WITHDRAWN'; method: ConsentMethod;
  policyVersion?: string; grantedAt: string; withdrawnAt?: string;
}
export interface ClinicConnection {
  clinicId: string; clinicName?: string; organizationName?: string; city?: string; connectedAt: string;
  consents: PatientConsent[];
}
export interface ShareCode { code: string; expiresAt: string }

// ---- Clinical records (Epic 06) ----
export type VisitType = 'NEW_PROBLEM' | 'FOLLOW_UP' | 'ROUTINE_CHECKUP' | 'EMERGENCY' | 'PROCEDURE';
export type VisitStatus = 'DRAFT' | 'FINALIZED';
export interface Symptom { description: string; duration?: string; severity?: 'MILD' | 'MODERATE' | 'SEVERE'; source: 'PATIENT_REPORTED' | 'CLINICIAN_OBSERVED' }
export interface VitalSigns {
  systolicMmHg?: number; diastolicMmHg?: number; heartRateBpm?: number; respiratoryRatePerMin?: number;
  temperatureC?: number; oxygenSaturationPct?: number; weightKg?: number; heightCm?: number;
}
export interface Diagnosis { code?: string; description: string; kind: 'PRIMARY' | 'SECONDARY'; certainty: 'CONFIRMED' | 'PROVISIONAL' | 'DIFFERENTIAL' }
export interface VisitContent {
  chiefComplaint?: string; symptoms: Symptom[]; vitals: VitalSigns; examinationFindings?: string;
  assessment?: string; diagnoses: Diagnosis[]; plan?: string; followUpDate?: string;
  specialtyValues?: Record<string, unknown>;
}
export interface MedicalVisit {
  id: string; patientId: string; doctorId: string; doctorName?: string; specialtyCode?: string;
  visitType: VisitType; visitDate: string; content: VisitContent; status: VisitStatus;
  finalizedAt?: string; amendmentCount: number; lastAmendedAt?: string; version: number;
  templateOwner?: string; templateCode?: string; templateVersion?: number;
}
export interface VisitSummary {
  id: string; visitDate: string; visitType: VisitType; status: VisitStatus; chiefComplaint?: string;
  primaryDiagnosis?: string; doctorName?: string; amendmentCount: number;
}
export interface VisitAmendment {
  id: string; sequence: number; reason: string; changedFields: string[]; before: VisitContent; after: VisitContent;
  amendedByName?: string; amendedAt: string;
}
export type HistoryCategory = 'ALLERGY' | 'CHRONIC_CONDITION' | 'CURRENT_MEDICATION' | 'PAST_SURGERY' | 'FAMILY_HISTORY' | 'SOCIAL_HISTORY' | 'IMMUNIZATION';
export interface HistoryEntry {
  id: string; category: HistoryCategory; title: string; details?: string;
  severity?: 'MILD' | 'MODERATE' | 'SEVERE' | 'LIFE_THREATENING'; reaction?: string; onsetDate?: string;
  status: 'ACTIVE' | 'RESOLVED' | 'ENTERED_IN_ERROR'; source: string; recordedByName?: string; createdAt: string; version: number;
}
export type OrderCategory = 'LABORATORY' | 'IMAGING' | 'CARDIOLOGY' | 'PATHOLOGY' | 'OTHER';
export interface ExamOrder {
  id: string; patientId: string; visitId: string; category: OrderCategory; testName: string;
  priority: 'ROUTINE' | 'URGENT'; clinicalIndication?: string; instructions?: string;
  status: 'ORDERED' | 'RESULTED' | 'CANCELLED'; origin: string; orderedByName?: string; orderedAt: string;
  resultSummary?: string; resultAbnormal?: boolean; resultedByName?: string; resultedAt?: string; cancelReason?: string;
  resultValues?: LabValue[];
  critical?: boolean; criticalValues?: string[]; criticalAcknowledgedAt?: string; criticalAcknowledgedByName?: string; criticalAction?: string;
}
export interface LabValue { name: string; value: string; unit?: string; refLow?: number; refHigh?: number; flag?: 'LOW' | 'NORMAL' | 'HIGH' }
export interface WorklistRow { order: ExamOrder; patientName?: string; medicalRecordNumber?: string }
export interface TimelineItem {
  kind: 'VISIT' | 'ORDER' | 'RESULT'; id: string; visitId?: string; at: string; title?: string; subtitle?: string; status: string;
}

// ---- Medical documents (Epic 07) ----
export type DocumentType = 'IMAGING' | 'LAB_REPORT' | 'CLINICAL_PHOTO' | 'REFERRAL' | 'DISCHARGE_SUMMARY' | 'PRESCRIPTION' | 'CONSENT_FORM' | 'ID_DOCUMENT' | 'OTHER';
export type MediaKind = 'IMAGE' | 'PDF' | 'VIDEO' | 'DICOM';
export interface MedicalDocument {
  id: string; patientId: string; visitId?: string; orderId?: string; documentType: DocumentType; mediaKind: MediaKind;
  title: string; description?: string; takenOn?: string; originalFileName: string; contentType: string; sizeBytes: number;
  scanStatus: 'NOT_SCANNED' | 'CLEAN'; scannedAt?: string; status: 'ACTIVE' | 'ENTERED_IN_ERROR'; uploadedByName?: string;
  extractionStatus: 'NOT_APPLICABLE' | 'PENDING' | 'COMPLETED' | 'FAILED' | 'UNAVAILABLE';
  createdAt: string; removalReason?: string;
  dicomStatus?: 'PENDING' | 'STORED' | 'FAILED'; dicomStudyUid?: string;
}

export interface DocumentExtraction {
  documentId: string; method: 'PDF_TEXT' | 'OCR'; languages?: string; pageCount: number; pagesProcessed: number;
  truncated: boolean; text: string; characterCount: number; completedAt: string;
}

// ---- Appointments (Epic 11) ----
export type AppointmentStatus = 'PENDING_PAYMENT' | 'BOOKED' | 'CHECKED_IN' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';
export interface Appointment {
  id: string; clinicId: string; clinicName?: string; patientId: string; patientName?: string; medicalRecordNumber?: string;
  doctorId: string; doctorName?: string; startAt: string; endAt: string; timezone: string; reason?: string;
  status: AppointmentStatus; source: 'STAFF' | 'PATIENT_PORTAL'; checkedInAt?: string; cancelReason?: string; visitId?: string;
  queueNumber?: number; calledAt?: string; room?: string;
  /** Online bookings keep the price the patient was shown. */
  feeMinor?: number; onlineDiscountPercent?: number; priceMinor?: number; currency?: string;
  pointsRedeemed?: number; pointsDiscountMinor?: number;
}
export interface DoctorView {
  userId: string; displayName?: string; hasSchedule: boolean; allowPatientBooking: boolean; slotMinutes: number;
  consultationFeeMinor: number; currency?: string; requirePrepayment: boolean;
  onlineDiscountPercent: number; onlinePriceMinor: number; position?: string;
}
export interface Slot { start: string; end: string }
export type Weekday = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';
export interface DoctorSchedule {
  doctorId: string; slotMinutes: number; allowPatientBooking: boolean; bookingWindowDays: number; minNoticeMinutes: number;
  consultationFeeMinor: number; requirePrepayment: boolean; refundCutoffHours: number; onlineDiscountPercent: number;
  weekly: { day: Weekday; start: string; end: string }[];
  timeOff: { from: string; to: string; reason?: string }[];
}

// ---- Notifications (Epic 14) ----
export type NotificationType = 'APPOINTMENT_CONFIRMED' | 'APPOINTMENT_REMINDER' | 'APPOINTMENT_CANCELLED' | 'APPOINTMENT_RESCHEDULED'
  | 'ONLINE_BOOKING_RECEIVED' | 'ONLINE_BOOKING_CANCELLED' | 'EXAM_RESULT_RECORDED' | 'CLINIC_CONNECTED'
  | 'PAYMENT_REFUNDED' | 'APPOINTMENT_PAYMENT_EXPIRED' | 'CHAT_REQUEST_RECEIVED' | 'CHAT_MESSAGE_RECEIVED' | 'CHAT_REPLY_RECEIVED' | 'CHAT_CLOSED' | 'PRESCRIPTION_READY'
  | 'FOLLOWUP_STARTED' | 'FOLLOWUP_CHECKIN_DUE' | 'FOLLOWUP_REPLY' | 'FOLLOWUP_ESCALATION'
  | 'CLINIC_MESSAGE' | 'STAFF_TASK_ASSIGNED' | 'SURVEY_REQUEST' | 'REVIEW_LOW_SCORE' | 'CRITICAL_RESULT' | 'BREAK_GLASS_USED' | 'SUPPORT_REPLY';
export type NotificationCategory = 'APPOINTMENTS' | 'CLINICAL' | 'ACCOUNT' | 'BILLING' | 'CHAT' | 'FOLLOWUP';
export interface AppNotification {
  id: string; type: NotificationType; category: NotificationCategory; params?: Record<string, string>; link?: string;
  organizationId?: string; clinicId?: string; createdAt: string; readAt?: string; emailStatus: 'NOT_SENT' | 'PENDING' | 'SENT' | 'FAILED';
}
export interface NotificationPreference { userId: string; emailCategories: NotificationCategory[] }

// ---- Payments (Epic 15) ----
export type PaymentStatus = 'CREATED' | 'PENDING' | 'PAID' | 'FAILED' | 'EXPIRED' | 'REFUNDED' | 'PARTIALLY_REFUNDED';
export interface PaymentTransaction {
  id: string; clinicId: string; clinicName?: string; patientName?: string; purpose: string; referenceId?: string; description?: string;
  amountMinor: number; currency: string; currencyDigits: number; refundedMinor: number; provider: string; status: PaymentStatus;
  checkoutUrl?: string; expiresAt?: string; paidAt?: string; refundedAt?: string; refundReason?: string; failureReason?: string; createdAt: string;
}
export interface BookingResult { appointment: Appointment; paymentId?: string; checkoutUrl?: string }

// ---- Urgent chat (Epic 12) ----
export type ChatStatus = 'PENDING_PAYMENT' | 'ACTIVE' | 'CLOSED' | 'EXPIRED' | 'CANCELLED';
export interface ChatSession {
  id: string; clinicId: string; clinicName?: string; doctorId: string; doctorName?: string; patientId: string; patientName?: string;
  paymentId?: string; priceMinor: number; currency: string; status: ChatStatus; emergencyNumber?: string; openedAt?: string;
  expiresAt?: string; closedAt?: string; summary?: string; doctorNotificationsMuted: boolean; doctorReplied: boolean;
  lastMessageAt?: string; unreadForDoctor: number; unreadForPatient: number;
}
export interface ChatMessage {
  id: string; sessionId: string; sender: 'PATIENT' | 'DOCTOR' | 'SYSTEM'; senderUserId?: string; text?: string; systemKey?: string;
  attachmentIds?: string[]; createdAt: string;
}
export interface ChatAttachment { id: string; fileName: string; contentType: string; mediaKind: 'IMAGE' | 'PDF'; sizeBytes: number }
export interface ChatSessionView { session: ChatSession; messages: ChatMessage[]; attachments: Record<string, ChatAttachment> }
export interface ChatSettings {
  enabled: boolean; acceptingNow: boolean; priceMinor: number; maxDurationHours: number; expectedReplyMinutes: number;
}
export interface ChatOffer {
  doctorId: string; doctorName: string; priceMinor: number; currency?: string; acceptingNow: boolean; expectedReplyMinutes: number; maxDurationHours: number;
}
export interface ChatRequestResult { session: ChatSession; paymentId?: string; checkoutUrl?: string }

// ---- Medications & prescriptions (Epic 10) ----
export interface MedIngredient { name: string; strength?: string; classes: string[] }
export interface Medication {
  id: string; brandName: string; brandNameAr?: string; ingredients: MedIngredient[]; form: string; strength?: string; defaultRoute?: string;
  prescriptionOnly: boolean; controlled: boolean;
}
export interface RxItem {
  id: string; medicationId?: string; displayName: string; ingredients: MedIngredient[]; form?: string; strength?: string;
  dose?: string; route?: string; frequency?: string; duration?: string; quantity?: string; instructions?: string; asNeeded: boolean;
  verified: boolean; controlled: boolean; source?: 'CLINICIAN' | 'AI_SUGGESTED';
}
export interface RxAlert { type: string; level: 'BLOCKING' | 'WARNING' | 'INFO'; code: string; itemIds: string[]; params: Record<string, string> }
export interface Prescription {
  id: string; clinicName?: string; clinicPhone?: string; clinicCity?: string; patientId: string; patientName?: string; medicalRecordNumber?: string;
  patientDateOfBirth?: string; patientGender?: string; visitId: string; createdByName?: string; prescriptionNumber: string;
  status: 'DRAFT' | 'FINALIZED' | 'CANCELLED'; items: RxItem[]; notes?: string;
  safety?: { checkedAt: string; alerts: RxAlert[]; catalogVersion?: string; interactionsVersion?: string; demoData: boolean };
  acknowledgements: { code: string; type: string; reason: string; at: string }[];
  finalizedAt?: string; finalizedByName?: string; cancelledAt?: string; cancelReason?: string; createdAt: string; version: number;
  clinicId?: string; finalizedBy?: string;
}

// ---- Specialty templates (Epic 08) ----
export interface LText { en?: string; ar?: string }
export type TemplateFieldType = 'TEXT' | 'TEXTAREA' | 'NUMBER' | 'SELECT' | 'MULTISELECT' | 'BOOLEAN' | 'DATE' | 'SCALE';
export interface TemplateField {
  key: string; type: TemplateFieldType; label: LText; help?: LText; unit?: string; min?: number; max?: number; step?: number;
  required: boolean; options: { value: string; label: LText }[];
}
export interface TemplateSection { key: string; title: LText; fields: TemplateField[] }
export interface SpecialtyTemplate {
  id: string; ownerKey: string; code: string; version: number; status: 'DRAFT' | 'PUBLISHED' | 'RETIRED'; name: LText;
  specialtyCode?: string; sections: TemplateSection[]; aiGuidance?: string; basedOn?: string; publishedAt?: string;
}
export interface TemplateSummary {
  id: string; ownerKey: string; code: string; version: number; name: LText; specialtyCode?: string; custom: boolean;
  status: 'DRAFT' | 'PUBLISHED' | 'RETIRED';
}

// ---- AI (Epic 09) ----
export type AiTask = 'HISTORY_SUMMARY' | 'EXAM_SUGGESTIONS' | 'MEDICATION_SUGGESTIONS';
export interface AiItem {
  id: string; kind: 'POINT' | 'EXAM' | 'MEDICATION'; text: string; category?: string; priority?: string; rationale?: string;
  sources: string[]; unsupported: boolean; inCatalog: boolean;
  options: { medicationId: string; brandName: string; strength?: string; form?: string }[];
  safetyAlerts: RxAlert[]; decision: 'PENDING' | 'ACCEPTED' | 'REJECTED'; decisionReason?: string; result?: string;
}
export interface AiSuggestion {
  id: string; patientId: string; visitId?: string; task: AiTask; status: 'PENDING_REVIEW' | 'REVIEWED' | 'FAILED';
  routing: 'INTERNAL' | 'EXTERNAL' | 'DEMO'; model: string; promptVersion: string; deidentified: boolean; language: string;
  summary?: string; gaps: string[]; unknownRefs: string[]; sources: { ref: string; type: string; recordId: string; label: string }[];
  items: AiItem[]; requestedByName?: string; createdAt: string; latencyMs: number;
}
export interface AiStatus {
  orgEnabled: boolean; orgAllowsExternal: boolean; configured: string[]; aiConsent: boolean; externalConsent: boolean;
  route?: 'INTERNAL' | 'EXTERNAL' | 'DEMO'; blockedReason?: string;
}

// ---- Follow-up (Epic 13) ----
export interface FollowUpCheckIn {
  id: string; number: number; dueAt: string; status: 'SCHEDULED' | 'DUE' | 'ANSWERED' | 'MISSED'; answeredAt?: string;
  answers?: Record<string, unknown>; redFlags: string[];
}
export interface FollowUpPlan {
  id: string; clinicName?: string; patientId: string; patientName?: string; visitId: string; doctorId: string; doctorName?: string;
  status: 'ACTIVE' | 'COMPLETED' | 'ENDED'; instructions: string; instructionItems: string[]; questionKeys: string[];
  checkIns: FollowUpCheckIn[]; emergencyNumber?: string; startedAt: string; endsAt: string; endedAt?: string;
  openEscalations: number; unreadForDoctor: number; unreadForPatient: number; lastActivityAt?: string; outcomeSummary?: string;
}
export interface FollowUpMessage {
  id: string; sender: 'PATIENT' | 'BOT' | 'DOCTOR' | 'SYSTEM';
  kind: 'CHECK_IN' | 'QUESTION' | 'BOT_ANSWER' | 'FORWARDED' | 'EMERGENCY' | 'DOCTOR_REPLY' | 'SYSTEM';
  text?: string; key?: string; params?: Record<string, string>; citations?: string[]; checkInId?: string; aiRouting?: string; createdAt: string;
}
export interface FollowUpEscalation {
  id: string; level: 'URGENT' | 'ROUTINE'; reason: 'RED_FLAG' | 'WORSENING' | 'QUESTION' | 'MISSED_CHECK_INS'; signs?: string[];
  detail?: string; status: 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED'; createdAt: string; note?: string; resolvedAt?: string;
}
export interface FollowUpView { plan: FollowUpPlan; messages: FollowUpMessage[]; escalations: FollowUpEscalation[]; form: SpecialtyTemplate }
export interface FollowUpQuestion { key: string; field: TemplateField; redFlag?: string }

// ---- Subscriptions (Epic 15) ----
export type Cycle = 'MONTHLY' | 'YEARLY';
export interface Plan {
  code: string; selectable: boolean; rank: number; name: { en: string; ar: string }; description?: { en: string; ar: string };
  limits: { clinics: number; doctors: number; staff: number; aiRequestsPerMonth: number }; features: string[];
  prices: Record<string, Partial<Record<Cycle, number>>>;
}
export type SubscriptionStatus = 'TRIALING' | 'ACTIVE' | 'PAST_DUE' | 'EXPIRED';
export interface Subscription {
  organizationId: string; planCode: string; status: SubscriptionStatus; cycle?: Cycle; currency: string; currentPeriodStart: string;
  currentPeriodEnd: string; trialEndsAt?: string; graceUntil?: string; cancelAtPeriodEnd: boolean; scheduledPlanCode?: string; scheduledCycle?: Cycle;
}
export interface Invoice {
  id: string; number?: string; organizationName: string; countryCode: string; status: 'OPEN' | 'PAID' | 'VOID'; kind: string; planCode: string; cycle: Cycle;
  currency: string; currencyDigits: number; lines: { description: string; amountMinor: number }[]; subtotalMinor: number; vatRate: number;
  vatMinor: number; totalMinor: number; periodStart?: string; periodEnd?: string; createdAt: string; paidAt?: string;
}
export interface BillingOverview {
  subscription: Subscription; plan?: Plan; usage: { clinics: number; doctors: number; staff: number; aiRequests: number }; invoices: Invoice[];
}
export interface Quote {
  planCode: string; cycle: Cycle; kind: string; currency: string; priceMinor: number; creditMinor: number; subtotalMinor: number;
  vatMinor: number; totalMinor: number; scheduled: boolean; effectiveAt: string;
}
export interface SubscriptionStatusView {
  planCode: string; status: SubscriptionStatus; trialEndsAt?: string; currentPeriodEnd: string; graceUntil?: string; cancelAtPeriodEnd: boolean;
}

// ---- Super-admin (Epic 16) ----
export interface AdminOverview {
  organizations: Record<string, number>; clinics: number; staffUsers: number; patientUsers: number; patients: number;
  subscriptionsByStatus: Record<string, number>; activeByPlan: Record<string, number>; monthlyRevenueByCurrency: Record<string, number>;
  trialsEndingIn7Days: number; payments30dByCurrency: Record<string, number>; aiRequests30d: number; deadJobs: number;
  openUrgentEscalations: number; rejectedWebhooks24h: number;
}
export interface AdminOrgRow {
  id: string; name: string; countryCode: string; type?: string; status: string; planCode?: string; subscriptionStatus?: string;
  periodEnd?: string; clinics: number; members: number; createdAt?: string;
}
export interface AdminOrgDetail {
  organization: Organization & { status: string; createdAt?: string }; ownerName?: string; ownerEmail?: string; subscription?: Subscription & { complimentary?: boolean; adminNote?: string };
  usage: { clinics: number; doctors: number; staff: number; aiRequests: number };
  clinics: { id: string; name: string; city?: string; specialtyCode?: string; createdAt?: string }[]; invoices: Invoice[];
  adminActions: { action: string; at: string; details: Record<string, unknown> }[];
}
export interface AdminAiRow {
  task: string; routing: string; requests: number; failed: number; itemsDecided: number; accepted: number; rejected: number;
  unsupportedItems: number; items: number; withUnknownRefs: number; avgLatencyMs: number;
}
export interface AdminAiQuality { days: number; rows: AdminAiRow[]; followUpBotAnswers: number; followUpForwarded: number;
  recentFailures: { id: string; task: string; routing: string; error: string; at: string }[] }
export interface AdminJobs { byStatus: Record<string, number>; byType: { type: string; status: string; count: number }[];
  dead: { id: string; type: string; organizationId?: string; attempts: number; lastError?: string; createdAt: string; completedAt?: string }[]; oldestPendingDue?: string }
export interface AdminSystem { health: Record<string, string>; configuration: Record<string, unknown>;
  drugData: { id: string; source: string; version: string; demo: boolean; records: number; importedAt: string }[] }

// ---- Clinic directory (patients find and book clinics) ----
export interface DirectoryClinic {
  id: string; name: string; organizationName?: string; city?: string; area?: string; street?: string; phone?: string;
  specialtyCode?: string; currency?: string; timezone?: string; bookableDoctors: number;
  lowestFeeMinor: number; lowestOnlinePriceMinor: number; bestOnlineDiscountPercent: number; connected: boolean;
  extraSpecialtyCodes?: string[]; slug?: string; logoUrl?: string; tagline?: string;
}
export interface DirectoryClinicDetail { clinic: DirectoryClinic; doctors: DoctorView[]; page?: PublicClinicPage }

// ---- Public profiles (doctor & clinic page) ----
export interface WeeklyHours { day: string; start: string; end: string }
export interface PublicDoctor {
  userId: string; title?: string; name?: string; specialtyCode?: string; headline?: string; bio?: string;
  education?: string[]; experienceYears?: number; languages?: string[]; services?: string[]; photoUrl?: string;
  bookable: boolean; feeMinor: number; onlinePriceMinor: number; onlineDiscountPercent: number; requirePrepayment: boolean;
  slotMinutes: number; hours?: WeeklyHours[]; position?: string;
}
export interface PublicClinicPage {
  clinicId: string; slug?: string; name: string; organizationName?: string; city?: string; area?: string; street?: string;
  addressNote?: string; mapUrl?: string; phone?: string; whatsapp?: string; email?: string; tagline?: string; about?: string;
  logoUrl?: string; coverUrl?: string; specialtyCode?: string; specialtyCodes?: string[]; services?: string[];
  facilities?: string[]; insurance?: string[]; workingHoursNote?: string; currency?: string; timezone?: string;
  doctors: PublicDoctor[]; listed: boolean; preview: boolean;
}
export interface DoctorProfileContent {
  title?: string; displayName?: string; specialtyCode?: string; headline?: string; bio?: string; education?: string[];
  experienceYears?: number | null; languages?: string[]; services?: string[]; photoId?: string;
}
export interface DoctorProfileView {
  draft: DoctorProfileContent; published?: DoctorProfileContent; publishedAt?: string; unpublishedChanges: boolean;
  draftPhotoUrl?: string; accountName?: string;
}
export interface ClinicProfileContent {
  tagline?: string; about?: string; logoId?: string; coverId?: string; phone?: string; whatsapp?: string; email?: string;
  mapUrl?: string; addressNote?: string; specialtyCodes?: string[]; services?: string[]; facilities?: string[];
  insurance?: string[]; workingHoursNote?: string;
}
export interface ClinicProfileView {
  clinicId: string; slug?: string; draft: ClinicProfileContent; published?: ClinicProfileContent; publishedAt?: string;
  unpublishedChanges: boolean; draftLogoUrl?: string; draftCoverUrl?: string; listed: boolean; clinicName: string;
}
export interface PrintHeader {
  clinicName: string; logoUrl?: string; address?: string; phone?: string; doctorTitle?: string; doctorName?: string;
  doctorSpecialtyCode?: string; doctorHeadline?: string; doctorEducation?: string[];
}

// ---- Cash desk & reports ----
export type CashType = 'INCOME' | 'EXPENSE' | 'REFUND';
export type CashMethod = 'CASH' | 'CARD' | 'WALLET' | 'INSTAPAY' | 'BANK_TRANSFER' | 'OTHER';
export interface CashEntry {
  id: string; type: CashType; amountMinor: number; currency?: string; method: CashMethod; category: string; description?: string;
  patientId?: string; patientName?: string; medicalRecordNumber?: string; appointmentId?: string; doctorId?: string; doctorName?: string;
  receiptNumber?: number; businessDate: string; recordedAt: string; recordedByName?: string;
  pointsRedeemed?: number; pointsDiscountMinor?: number;
  voided: boolean; voidReason?: string; voidedAt?: string;
}
export interface CashDayClose {
  businessDate: string; expectedCashMinor: number; countedCashMinor: number; differenceMinor: number; incomeMinor: number;
  expenseMinor: number; refundMinor: number; note?: string; closedAt: string; closedByName?: string;
}
export interface CashDaySummary {
  incomeMinor: number; refundMinor: number; expenseMinor: number; netMinor: number; expectedCashMinor: number; receipts: number;
  byMethod: { method: CashMethod; incomeMinor: number; refundMinor: number; expenseMinor: number; netMinor: number }[];
  onlinePaidMinor: number; onlinePayments: number;
}
export interface CashDay { date: string; currency?: string; today: boolean; entries: CashEntry[]; summary: CashDaySummary; closed?: CashDayClose }
export interface CashReceipt { entry: CashEntry; clinicName: string; clinicPhone?: string; clinicAddress?: string; timezone?: string }
export interface ReportSummary {
  from: string; to: string; currency?: string;
  totals: { deskIncomeMinor: number; onlineIncomeMinor: number; refundMinor: number; expenseMinor: number; netMinor: number;
    appointments: number; completed: number; cancelled: number; noShows: number; onlineBookings: number; visits: number; newPatients: number };
  days: { date: string; deskIncomeMinor: number; onlineIncomeMinor: number; refundMinor: number; expenseMinor: number; netMinor: number;
    appointments: number; completed: number; visits: number; newPatients: number }[];
  doctors: { doctorId: string; doctorName?: string; incomeMinor: number; appointments: number; completed: number; visits: number }[];
  methods: { method: string; incomeMinor: number; refundMinor: number; expenseMinor: number }[];
  categories: { type: CashType; category: string; amountMinor: number; count: number }[];
}

// ---- Roles and permissions ----
export interface CustomRole { id: string; name: string; description?: string; clinicId?: string | null; permissions: Permission[] }
export interface RoleCatalog {
  systemRoles: { code: string; scope: 'ORGANIZATION' | 'CLINIC'; permissions: Permission[] }[];
  clinicPermissions: Permission[];
}

// ---- Organization doctors ----
export interface OrgDoctor {
  userId: string; name?: string; email?: string; position?: string; specialtyCode?: string; photoUrl?: string;
  clinics: { clinicId: string; clinicName?: string; membershipId: string; status: 'ACTIVE' | 'SUSPENDED' }[];
}
export interface OrgDoctors {
  doctors: OrgDoctor[];
  invited: { invitationId: string; email: string; clinicId: string; clinicName?: string; position?: string; expiresAt: string }[];
}

// ---- Points program ----
export interface LoyaltyProgram {
  clinicId?: string; enabled: boolean; pointsPerVisit: number; amountPerPointMinor: number; pointValueMinor: number;
  minRedeemPoints: number; maxDiscountPercent: number; expiryMonths: number; onlineRedemption: boolean;
}
export interface LoyaltyTransaction {
  id: string; type: 'EARN_VISIT' | 'EARN_PAYMENT' | 'REDEEM' | 'REVERSE' | 'ADJUST'; points: number; discountMinor?: number;
  currency?: string; appointmentId?: string; note?: string; createdAt: string; expiresAt?: string;
}
export interface LoyaltySummary {
  clinicId: string; clinicName: string; currency?: string; program: LoyaltyProgram; points: number; valueMinor: number;
  expiringPoints: number; nextExpiry?: string; history: LoyaltyTransaction[];
}

// ---- Voice assistant ----
export type VoiceKind = 'SET_HOURS' | 'DAYS_OFF' | 'TIME_OFF' | 'SLOT_MINUTES' | 'FEE' | 'ONLINE_DISCOUNT' | 'ONLINE_BOOKING' | 'INVITE';
export interface VoiceCommand {
  kind: VoiceKind; days?: string[]; start?: string; end?: string; from?: string; to?: string; minutes?: number;
  amountMajor?: number; percent?: number; email?: string; role?: string; on?: boolean;
}
export interface VoiceInterpretation { text: string; commands: VoiceCommand[]; notUnderstood: string[] }

// ---- Saved prescription sets ----
export interface RxSetItem { medicationId?: string; label?: string; dose?: string; route?: string; frequency?: string; duration?: string; quantity?: string; instructions?: string; asNeeded: boolean }
export interface RxSet { id: string; name: string; items: RxSetItem[]; createdBy: string; createdByName?: string; timesUsed: number }

// ---- AI visit scribe ----
export interface ScribeResult {
  id: string; chiefComplaint: string; subjective: string; objective: string; assessment: string; plan: string;
  diagnoses: { description: string; icd10?: string; certainty: 'PROVISIONAL' | 'DIFFERENTIAL' }[];
  questions: string[]; medications: { genericName: string; rationale: string }[]; gaps: string[]; model: string; demo: boolean;
}
