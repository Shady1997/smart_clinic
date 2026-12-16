import { api } from '@/services/api';
import type { ConsentMethod, ConsentType, Gender, PageResult, PatientConsent, PatientSummary, PatientView } from '@/types/api';

export interface PatientForm {
  fullName: string; phone?: string; email?: string; dateOfBirth?: string; gender?: Gender; nationalId?: string;
  city?: string; addressDetails?: string; emergencyContactName?: string; emergencyContactPhone?: string;
  confirmNotDuplicate?: boolean; whatsappOptIn?: boolean;
}

const clean = <T extends object>(o: T) =>
  Object.fromEntries(Object.entries(o).filter(([, v]) => v !== '' && v !== undefined)) as Partial<T>;

export interface MergePreview { keepId: string; mergeId: string; keepName?: string; mergeName?: string; counts: Record<string, number>; warnings: string[] }

export const patientApi = {
  search: (query: string, page: number, tag?: string) =>
    api<PageResult<PatientSummary>>({ url: '/patients', params: { query: query || undefined, tag: tag || undefined, page, size: 20 } }),
  setTags: (id: string, tags: string[]) => api<PatientView>({ method: 'PUT', url: `/patients/${id}/tags`, data: { tags } }),
  clinicTags: () => api<string[]>({ url: '/patients/tags' }),
  mergePreview: (keepId: string, mergePatientId: string) =>
    api<MergePreview>({ url: `/patients/${keepId}/merge/preview`, params: { mergePatientId } }),
  merge: (keepId: string, mergePatientId: string, reason: string) =>
    api<{ keptPatientId: string; moved: Record<string, number> }>({ method: 'POST', url: `/patients/${keepId}/merge`, data: { mergePatientId, reason } }),
  get: (id: string) => api<PatientView>({ url: `/patients/${id}` }),
  create: (f: PatientForm) => api<PatientView>({ method: 'POST', url: '/patients', data: clean(f) }),
  connect: (code: string, confirmNotDuplicate = false) =>
    api<PatientView>({ method: 'POST', url: '/patients/connect', data: { code, confirmNotDuplicate } }),
  consents: (id: string) => api<PatientConsent[]>({ url: `/patients/${id}/consents` }),
  recordConsent: (id: string, type: ConsentType, method: ConsentMethod, language: string) =>
    api<PatientConsent>({ method: 'POST', url: `/patients/${id}/consents`, data: { type, method, language } }),
  withdrawConsent: (id: string, consentId: string, method: ConsentMethod) =>
    api<PatientConsent>({ method: 'POST', url: `/patients/${id}/consents/${consentId}/withdraw`, data: { method } }),
};
