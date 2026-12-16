import { api } from '@/services/api';

export type FieldType = 'TEXT' | 'LONG_TEXT' | 'NUMBER' | 'DATE' | 'YES_NO' | 'CHOICE' | 'MULTI_CHOICE' | 'CONSENT';
export const FIELD_TYPES: FieldType[] = ['TEXT', 'LONG_TEXT', 'NUMBER', 'DATE', 'YES_NO', 'CHOICE', 'MULTI_CHOICE', 'CONSENT'];
export interface IntakeField { key: string; label: string; labelAr?: string; type: FieldType; required: boolean; options: string[]; help?: string }
export interface IntakeTemplate { id: string; name: string; active: boolean; fields: IntakeField[] }
export interface IntakeRequest {
  id: string; templateName: string; fields: IntakeField[]; patientName?: string; status: 'PENDING' | 'SUBMITTED' | 'CANCELLED';
  answers: Record<string, unknown>; createdAt: string; submittedAt?: string; expiresAt: string;
}
export interface PublicForm { clinicName: string; formName: string; patientFirstName?: string; fields: IntakeField[]; submitted: boolean; expiresAt: string }

export const intakeApi = {
  templates: () => api<IntakeTemplate[]>({ url: '/intake/templates' }),
  create: (t: Omit<IntakeTemplate, 'id'>) => api<IntakeTemplate>({ method: 'POST', url: '/intake/templates', data: t }),
  update: (id: string, t: Omit<IntakeTemplate, 'id'>) => api<IntakeTemplate>({ method: 'PUT', url: `/intake/templates/${id}`, data: t }),
  starter: () => api<IntakeTemplate>({ method: 'POST', url: '/intake/templates/starter' }),
  send: (templateId: string, patientId?: string, appointmentId?: string) =>
    api<{ request: IntakeRequest; path: string }>({ method: 'POST', url: '/intake/requests', data: { templateId, patientId, appointmentId } }),
  forPatient: (patientId: string) => api<IntakeRequest[]>({ url: `/patients/${patientId}/intake` }),
  open: (token: string) => api<PublicForm>({ url: `/public/intake/${token}` }),
  submit: (token: string, answers: Record<string, unknown>) => api<void>({ method: 'POST', url: `/public/intake/${token}`, data: answers }),
};

/** The question in the reader's language. */
export function fieldLabel(f: IntakeField, lang: string) { return lang === 'ar' && f.labelAr ? f.labelAr : f.label; }

export function answerText(_f: IntakeField, v: unknown, yes: string, no: string) {
  if (v === undefined || v === null || v === '') return '—';
  if (typeof v === 'boolean') return v ? yes : no;
  if (Array.isArray(v)) return v.join('، ');
  return String(v);
}
