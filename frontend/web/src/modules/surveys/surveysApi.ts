import { api } from '@/services/api';

export interface SurveyResponse {
  id: string; patientName?: string; doctorName?: string; rating?: number; recommend?: number; comment?: string; allowPublish: boolean;
  published: boolean; submittedAt?: string; publicName?: string; clinicReply?: string;
}
export interface SurveyStats { answered: number; averageRating: number; promoters: number; detractors: number; nps: number; published: number }

export const surveysApi = {
  list: (low = false) => api<SurveyResponse[]>({ url: '/surveys', params: { low } }),
  stats: () => api<SurveyStats>({ url: '/surveys/stats' }),
  moderate: (id: string, publish: boolean, reply?: string) => api<SurveyResponse>({ method: 'POST', url: `/surveys/${id}/moderate`, data: { publish, reply } }),
  send: (appointmentId: string) => api<boolean>({ method: 'POST', url: `/appointments/${appointmentId}/survey` }),
  open: (token: string) => api<{ clinicName: string; doctorName?: string; patientFirstName?: string; answered: boolean }>({ url: `/public/surveys/${token}` }),
  answer: (token: string, a: { rating: number; recommend?: number; comment?: string; allowPublish: boolean }) =>
    api<void>({ method: 'POST', url: `/public/surveys/${token}`, data: a }),
};
