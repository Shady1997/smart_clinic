import { api } from '@/services/api';
import type { AiStatus, AiSuggestion } from '@/types/api';

export const aiApi = {
  status: (patientId: string) => api<AiStatus>({ url: `/patients/${patientId}/ai/status` }),
  summary: (patientId: string, language: string, visitId?: string) =>
    api<AiSuggestion>({ method: 'POST', url: `/patients/${patientId}/ai/summary`, data: { visitId, language }, timeout: 90_000 }),
  exams: (patientId: string, visitId: string, language: string) =>
    api<AiSuggestion>({ method: 'POST', url: `/patients/${patientId}/ai/exam-suggestions`, data: { visitId, language }, timeout: 90_000 }),
  medications: (patientId: string, visitId: string, language: string) =>
    api<AiSuggestion>({ method: 'POST', url: `/patients/${patientId}/ai/medication-suggestions`, data: { visitId, language }, timeout: 90_000 }),
  list: (patientId: string, visitId?: string) => api<AiSuggestion[]>({ url: `/patients/${patientId}/ai/suggestions`, params: { visitId } }),
  accept: (id: string, itemId: string, body?: { priority?: string; medicationId?: string }) =>
    api<AiSuggestion>({ method: 'POST', url: `/ai/suggestions/${id}/items/${itemId}/accept`, data: body ?? {} }),
  reject: (id: string, itemId: string, reason?: string) =>
    api<AiSuggestion>({ method: 'POST', url: `/ai/suggestions/${id}/items/${itemId}/reject`, data: { reason } }),
};
