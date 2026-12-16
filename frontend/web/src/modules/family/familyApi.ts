import { api } from '@/services/api';
import type { Appointment } from '@/types/api';

export type Relationship = 'PARENT' | 'LEGAL_GUARDIAN' | 'SPOUSE' | 'CHILD' | 'SIBLING' | 'CAREGIVER';
export interface GuardianLink { id: string; patientId: string; guardianPatientId: string; guardianName?: string; relationship: Relationship }
export interface Dependent { patientId: string; name: string; clinicId: string; clinicName?: string; relationship: Relationship; upcoming: Appointment[] }
export const RELATIONSHIPS: Relationship[] = ['PARENT', 'LEGAL_GUARDIAN', 'SPOUSE', 'CHILD', 'SIBLING', 'CAREGIVER'];

export const familyApi = {
  guardians: (patientId: string) => api<GuardianLink[]>({ url: `/patients/${patientId}/guardians` }),
  add: (patientId: string, guardianPatientId: string, relationship: Relationship) =>
    api<GuardianLink>({ method: 'POST', url: `/patients/${patientId}/guardians`, data: { guardianPatientId, relationship } }),
  remove: (patientId: string, linkId: string) => api<void>({ method: 'DELETE', url: `/patients/${patientId}/guardians/${linkId}` }),
  mine: () => api<Dependent[]>({ url: '/me/family' }),
};
