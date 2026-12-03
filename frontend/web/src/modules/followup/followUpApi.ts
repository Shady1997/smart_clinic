import { api } from '@/services/api';
import type { FollowUpPlan, FollowUpQuestion, FollowUpView } from '@/types/api';

export const followUpApi = {
  library: () => api<FollowUpQuestion[]>({ url: '/follow-ups/question-library' }),
  start: (visitId: string, instructions: string, checkInDays: number[], questionKeys: string[]) =>
    api<FollowUpPlan>({ method: 'POST', url: `/visits/${visitId}/follow-ups`, data: { instructions, checkInDays, questionKeys } }),
  list: (includeFinished = false) => api<FollowUpPlan[]>({ url: '/follow-ups', params: { includeFinished } }),
  forPatient: (patientId: string) => api<FollowUpPlan[]>({ url: `/patients/${patientId}/follow-ups` }),
  get: (id: string) => api<FollowUpView>({ url: `/follow-ups/${id}` }),
  read: (id: string) => api<void>({ method: 'POST', url: `/follow-ups/${id}/read` }),
  reply: (id: string, text: string) => api<FollowUpView>({ method: 'POST', url: `/follow-ups/${id}/messages`, data: { text } }),
  escalation: (id: string, escalationId: string, resolve: boolean, note?: string) =>
    api<FollowUpView>({ method: 'POST', url: `/follow-ups/${id}/escalations/${escalationId}/${resolve ? 'resolve' : 'acknowledge'}`, data: { note } }),
  end: (id: string) => api<FollowUpView>({ method: 'POST', url: `/follow-ups/${id}/end` }),
  mine: () => api<FollowUpPlan[]>({ url: '/me/follow-ups' }),
  mineOne: (id: string) => api<FollowUpView>({ url: `/me/follow-ups/${id}` }),
  myRead: (id: string) => api<void>({ method: 'POST', url: `/me/follow-ups/${id}/read` }),
  checkIn: (id: string, checkInId: string, answers: Record<string, unknown>, note?: string) =>
    api<FollowUpView>({ method: 'POST', url: `/me/follow-ups/${id}/check-ins/${checkInId}`, data: { answers, note } }),
  ask: (id: string, text: string) => api<FollowUpView>({ method: 'POST', url: `/me/follow-ups/${id}/questions`, data: { text }, timeout: 90_000 }),
};
