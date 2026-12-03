import { api } from '@/services/api';
import type { Medication, Prescription } from '@/types/api';

export interface RxItemInput {
  medicationId?: string; displayName?: string; dose?: string; route?: string; frequency?: string; duration?: string;
  quantity?: string; instructions?: string; asNeeded: boolean;
}

export const rxApi = {
  search: (q: string) => api<Medication[]>({ url: '/medications/search', params: { q } }),
  alternatives: (id: string) => api<Medication[]>({ url: `/medications/${id}/alternatives` }),
  create: (visitId: string) => api<Prescription>({ method: 'POST', url: `/visits/${visitId}/prescriptions` }),
  forVisit: (visitId: string) => api<Prescription[]>({ url: `/visits/${visitId}/prescriptions` }),
  forPatient: (patientId: string) => api<Prescription[]>({ url: `/patients/${patientId}/prescriptions` }),
  get: (id: string) => api<Prescription>({ url: `/prescriptions/${id}` }),
  save: (id: string, items: RxItemInput[], notes: string | undefined, version: number) =>
    api<Prescription>({ method: 'PUT', url: `/prescriptions/${id}`, data: { items, notes, version } }),
  finalize: (id: string, acknowledgements: { code: string; reason: string }[], version: number) =>
    api<Prescription>({ method: 'POST', url: `/prescriptions/${id}/finalize`, data: { acknowledgements, version } }),
  cancel: (id: string, reason?: string) => api<Prescription>({ method: 'POST', url: `/prescriptions/${id}/cancel`, data: { reason } }),
  mine: () => api<Prescription[]>({ url: '/me/prescriptions' }),
  mineOne: (id: string) => api<Prescription>({ url: `/me/prescriptions/${id}` }),
};

export const FREQUENCIES = ['once daily', 'twice daily', 'every 8 hours', 'every 6 hours', 'at bedtime', 'before meals', 'as needed'];
export const ROUTES = ['oral', 'topical', 'inhalation', 'intramuscular', 'intravenous', 'subcutaneous', 'eye', 'ear', 'nasal', 'rectal'];
