import { api } from '@/services/api';

export type Trigger = 'APPOINTMENT_BOOKED' | 'APPOINTMENT_COMPLETED' | 'APPOINTMENT_NO_SHOW' | 'APPOINTMENT_CANCELLED' | 'INTAKE_SUBMITTED'
  | 'SURVEY_LOW_SCORE' | 'INVOICE_OVERDUE' | 'PATIENT_BIRTHDAY' | 'NO_VISIT_FOR_DAYS';
export const TRIGGERS: Trigger[] = ['APPOINTMENT_BOOKED', 'APPOINTMENT_COMPLETED', 'APPOINTMENT_NO_SHOW', 'APPOINTMENT_CANCELLED', 'INTAKE_SUBMITTED',
  'SURVEY_LOW_SCORE', 'INVOICE_OVERDUE', 'PATIENT_BIRTHDAY', 'NO_VISIT_FOR_DAYS'];
export type Action = 'SEND_MESSAGE' | 'CREATE_TASK' | 'SEND_SURVEY' | 'ADD_TAG';
export type Channel = 'IN_APP' | 'EMAIL' | 'SMS' | 'WHATSAPP';
export const CHANNELS: Channel[] = ['IN_APP', 'WHATSAPP', 'SMS', 'EMAIL'];
export interface Step { delayMinutes: number; action: Action; channels: Channel[]; text?: string; assigneeId?: string; tag?: string }
export interface Rule { id: string; name: string; trigger: Trigger; active: boolean; days?: number; doctorId?: string; tag?: string; steps: Step[]; runs: number; lastRunAt?: string }
export interface Run { id: string; ruleName: string; patientName?: string; stepIndex: number; action: Action; status: 'SCHEDULED' | 'DONE' | 'SKIPPED' | 'FAILED'; runAt: string; doneAt?: string; result?: string }

export const automationApi = {
  list: () => api<Rule[]>({ url: '/automations' }),
  runs: (ruleId?: string) => api<Run[]>({ url: '/automations/runs', params: { ruleId } }),
  create: (r: Omit<Rule, 'id' | 'runs' | 'lastRunAt'>) => api<Rule>({ method: 'POST', url: '/automations', data: r }),
  update: (id: string, r: Omit<Rule, 'id' | 'runs' | 'lastRunAt'>) => api<Rule>({ method: 'PUT', url: `/automations/${id}`, data: r }),
  active: (id: string, active: boolean) => api<Rule>({ method: 'POST', url: `/automations/${id}/active`, data: { active } }),
  remove: (id: string) => api<void>({ method: 'DELETE', url: `/automations/${id}` }),
  recommended: (lang: string) => api<Rule[]>({ method: 'POST', url: '/automations/recommended', params: { lang } }),
};
