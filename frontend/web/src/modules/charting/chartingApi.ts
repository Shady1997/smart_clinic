import { api } from '@/services/api';
import type { ExamOrder } from '@/types/api';

// ---- Dental chart ----
export type ToothCondition = 'HEALTHY' | 'CARIES' | 'FILLED' | 'CROWN' | 'ROOT_CANAL' | 'FRACTURED' | 'MISSING' | 'IMPLANT' | 'BRIDGE' | 'EXTRACTION_PLANNED' | 'TREATMENT_PLANNED';
export const TOOTH_CONDITIONS: ToothCondition[] = ['HEALTHY', 'CARIES', 'FILLED', 'CROWN', 'ROOT_CANAL', 'FRACTURED', 'MISSING', 'IMPLANT', 'BRIDGE', 'EXTRACTION_PLANNED', 'TREATMENT_PLANNED'];
export type Surface = 'M' | 'D' | 'O' | 'B' | 'L';
export type Dentition = 'PERMANENT' | 'PRIMARY' | 'MIXED';
export interface Tooth { condition: ToothCondition; surfaces: Surface[]; note?: string; updatedAt?: string; updatedByName?: string }
export interface ToothChange { tooth: string; from?: ToothCondition; to: ToothCondition; surfaces: Surface[]; note?: string; at: string; byName?: string }
export interface DentalChart { id?: string; dentition: Dentition; teeth: Record<string, Tooth>; history: ToothChange[] }

// ---- Growth ----
export type Indicator = 'WFA' | 'LHFA' | 'HCFA';
export interface GrowthPoint {
  id: string; source: 'ENTRY' | 'VISIT'; date: string; ageMonths: number; weightKg?: number; heightCm?: number; headCm?: number; bmi?: number;
  z: Partial<Record<Indicator, number>>; percentile: Partial<Record<Indicator, number>>;
}
export interface CurvePoint { month: number; p3: number; p15: number; p50: number; p85: number; p97: number }
export interface GrowthView {
  dateOfBirth?: string; gender: string; officialTables: boolean; canChart: boolean; points: GrowthPoint[]; curves: Partial<Record<Indicator, CurvePoint[]>>;
}

// ---- Vaccinations ----
export type VaccineStatus = 'GIVEN' | 'GIVEN_ELSEWHERE' | 'REFUSED' | 'CONTRAINDICATED';
export type VaccineSite = 'LEFT_ARM' | 'RIGHT_ARM' | 'LEFT_THIGH' | 'RIGHT_THIGH' | 'ORAL' | 'OTHER';
export type DueState = 'DONE' | 'OVERDUE' | 'DUE' | 'UPCOMING' | 'DECLINED';
export interface Vaccination {
  id: string; code: string; name: string; doseNumber: number; status: VaccineStatus; givenOn: string; lotNumber?: string; lotExpiry?: string;
  site?: VaccineSite; note?: string; byName?: string;
}
export interface DueDose { code: string; name: string; doseNumber: number; ageDays: number; dueOn?: string; state: DueState; vaccinationId?: string }
export interface VaccineCard { dateOfBirth?: string; exampleSchedule: boolean; schedule: DueDose[]; records: Vaccination[] }
export interface ScheduleDose { code: string; name: string; doseNumber: number; ageDays: number; note?: string }
export interface VaccineSchedule { name: string; doses: ScheduleDose[]; example: boolean }
export interface VaccineInput {
  code: string; name: string; doseNumber: number; status: VaccineStatus; givenOn: string; lotNumber?: string; lotExpiry?: string; site?: VaccineSite;
  note?: string; stockItemId?: string;
}
export interface PortalVaccines { patientId: string; name: string; self: boolean; clinicId: string; clinicName?: string; records: Vaccination[] }

// ---- Body diagram ----
export type BodyView = 'FRONT' | 'BACK';
export type MarkKind = 'PAIN' | 'LESION' | 'RASH' | 'WOUND' | 'SWELLING' | 'SCAR' | 'BURN' | 'OTHER';
export const MARK_KINDS: MarkKind[] = ['PAIN', 'LESION', 'RASH', 'WOUND', 'SWELLING', 'SCAR', 'BURN', 'OTHER'];
export interface BodyMark {
  id: string; view: BodyView; x: number; y: number; kind: MarkKind; label?: string; note?: string; severity?: number;
  status: 'ACTIVE' | 'RESOLVED' | 'ENTERED_IN_ERROR'; recordedAt: string; byName?: string; visitId?: string;
}

// ---- Referral letters ----
export type Urgency = 'ROUTINE' | 'SOON' | 'URGENT';
export interface ReferralLetter {
  id?: string; patientId: string; patientName?: string; visitId?: string; number?: string; status?: 'DRAFT' | 'ISSUED' | 'CANCELLED'; urgency?: Urgency;
  toSpecialty?: string; toName?: string; toFacility?: string; toContact?: string; reason?: string; question?: string; history?: string; findings?: string;
  diagnoses?: string; medications?: string; allergies?: string; investigations?: string; doctorName?: string; issuedAt?: string; createdAt?: string; clinicId?: string;
}
export type ReferralInput = Omit<ReferralLetter, 'id' | 'patientId' | 'patientName' | 'number' | 'status' | 'doctorName' | 'issuedAt' | 'createdAt' | 'clinicId'>;

// ---- Labs ----
export interface TrendPoint { at: string; value: number; text: string; flag?: 'LOW' | 'NORMAL' | 'HIGH'; refLow?: number; refHigh?: number; orderId: string }
export interface LabSeries { name: string; unit?: string; points: TrendPoint[]; latest: TrendPoint; change?: number; anyAbnormal: boolean }
export interface CriticalRow { order: ExamOrder; patientName?: string }
export interface CriticalLimit { names: string[]; unit?: string; below?: number; above?: number }
export interface CriticalLimits { limits: CriticalLimit[]; starter: boolean }

// ---- Patient header card and diagnosis timeline ----
export interface SummaryCard {
  ageText?: string; ageYears?: number; ageMonths?: number; sex: string;
  allergies: { title: string; severity?: 'MILD' | 'MODERATE' | 'SEVERE' | 'LIFE_THREATENING'; reaction?: string }[];
  conditions: string[]; medicines: string[];
  lastVisit?: { id: string; at: string; doctorName?: string; diagnosis?: string };
  next?: { id: string; at: string; doctorName?: string };
  lastVitals?: { systolicMmHg?: number; diastolicMmHg?: number; heartRateBpm?: number; temperatureC?: number; oxygenSaturationPct?: number; weightKg?: number; heightCm?: number };
  lastVitalsAt?: string; criticalOpen: number; abnormalRecent: number; tasksOpen: number; vaccinesOverdue: number; bodyMarksActive: number;
}
export interface DiagnosisLane {
  key: string; code?: string; description: string; source: 'CONDITION' | 'VISIT'; onset?: string; first?: string; last?: string; count: number; active: boolean;
  occurrences: { at: string; visitId: string; certainty?: string; doctorName?: string }[];
}

const P = (id: string) => `/patients/${id}`;

export const chartingApi = {
  dental: (id: string) => api<DentalChart>({ url: `${P(id)}/dental` }),
  setTooth: (id: string, tooth: string, body: { condition: ToothCondition; surfaces: Surface[]; note?: string }) =>
    api<DentalChart>({ method: 'PUT', url: `${P(id)}/dental/teeth/${tooth}`, data: body }),
  setDentition: (id: string, dentition: Dentition) => api<DentalChart>({ method: 'PUT', url: `${P(id)}/dental/dentition`, data: { dentition } }),

  growth: (id: string) => api<GrowthView>({ url: `${P(id)}/growth` }),
  measure: (id: string, body: { measuredOn: string; weightKg?: number; heightCm?: number; headCm?: number; note?: string }) =>
    api<unknown>({ method: 'POST', url: `${P(id)}/growth`, data: body }),
  unmeasure: (id: string, mId: string) => api<void>({ method: 'DELETE', url: `${P(id)}/growth/${mId}` }),

  vaccines: (id: string) => api<VaccineCard>({ url: `${P(id)}/vaccinations` }),
  vaccinate: (id: string, body: VaccineInput) => api<Vaccination>({ method: 'POST', url: `${P(id)}/vaccinations`, data: body }),
  unvaccinate: (id: string, vId: string) => api<void>({ method: 'DELETE', url: `${P(id)}/vaccinations/${vId}` }),
  schedule: () => api<VaccineSchedule>({ url: '/vaccine-schedule' }),
  saveSchedule: (name: string, doses: ScheduleDose[]) => api<VaccineSchedule>({ method: 'PUT', url: '/vaccine-schedule', data: { name, doses } }),
  myVaccines: () => api<PortalVaccines[]>({ url: '/me/vaccinations' }),

  marks: (id: string, all = false) => api<BodyMark[]>({ url: `${P(id)}/body-marks`, params: { all } }),
  addMark: (id: string, body: { view: BodyView; x: number; y: number; kind: MarkKind; label?: string; note?: string; severity?: number; visitId?: string }) =>
    api<BodyMark>({ method: 'POST', url: `${P(id)}/body-marks`, data: body }),
  markStatus: (id: string, mId: string, status: BodyMark['status']) => api<BodyMark>({ method: 'POST', url: `${P(id)}/body-marks/${mId}/status`, data: { status } }),

  referrals: (id: string) => api<ReferralLetter[]>({ url: `${P(id)}/referrals` }),
  prefill: (id: string, visitId?: string) => api<ReferralLetter>({ url: `${P(id)}/referrals/prefill`, params: { visitId } }),
  createReferral: (id: string, body: ReferralInput) => api<ReferralLetter>({ method: 'POST', url: `${P(id)}/referrals`, data: body }),
  referral: (rId: string) => api<ReferralLetter>({ url: `/referrals/${rId}` }),
  updateReferral: (rId: string, body: ReferralInput) => api<ReferralLetter>({ method: 'PUT', url: `/referrals/${rId}`, data: body }),
  issueReferral: (rId: string) => api<ReferralLetter>({ method: 'POST', url: `/referrals/${rId}/issue` }),
  cancelReferral: (rId: string) => api<ReferralLetter>({ method: 'POST', url: `/referrals/${rId}/cancel` }),
  myReferrals: () => api<ReferralLetter[]>({ url: '/me/referrals' }),

  labTrends: (id: string) => api<LabSeries[]>({ url: `${P(id)}/lab-trends` }),
  critical: (all = false) => api<CriticalRow[]>({ url: '/labs/critical', params: { all } }),
  acknowledge: (orderId: string, action: string) => api<ExamOrder>({ method: 'POST', url: `/orders/${orderId}/acknowledge-critical`, data: { action } }),
  limits: () => api<CriticalLimits>({ url: '/labs/critical-limits' }),
  saveLimits: (limits: CriticalLimit[]) => api<CriticalLimits>({ method: 'PUT', url: '/labs/critical-limits', data: { limits } }),

  summaryCard: (id: string) => api<SummaryCard>({ url: `${P(id)}/summary-card` }),
  diagnosisTimeline: (id: string) => api<DiagnosisLane[]>({ url: `${P(id)}/diagnosis-timeline` }),
};
