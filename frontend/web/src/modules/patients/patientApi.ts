import { api } from '@/services/api';
import type { ConsentMethod, ConsentType, Gender, PageResult, PatientConsent, PatientSummary, PatientView } from '@/types/api';

export interface PatientForm {
  fullName: string; phone?: string; email?: string; dateOfBirth?: string; gender?: Gender; nationalId?: string;
  city?: string; addressDetails?: string; emergencyContactName?: string; emergencyContactPhone?: string;
  confirmNotDuplicate?: boolean; whatsappOptIn?: boolean;
}

const clean = <T extends object>(o: T) =>
  Object.fromEntries(Object.entries(o).filter(([, v]) => v !== '' && v !== undefined)) as Partial<T>;

export const patientApi = {
  search: (query: string, page: number) =>
    api<PageResult<PatientSummary>>({ url: '/patients', params: { query: query || undefined, page, size: 20 } }),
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
