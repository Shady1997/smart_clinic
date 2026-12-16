import { api } from '@/services/api';

export interface StaffTask {
  id: string; title: string; details?: string; patientId?: string; patientName?: string; assigneeId?: string; assigneeName?: string;
  dueAt?: string; priority: 'NORMAL' | 'HIGH'; status: 'OPEN' | 'DONE' | 'CANCELLED'; source: 'MANUAL' | 'AUTOMATION' | 'SURVEY' | 'WEBSITE_ASSISTANT';
  contactPhone?: string; doneAt?: string; doneNote?: string; createdAt: string;
}
export interface TaskInput { title: string; details?: string; patientId?: string; assigneeId?: string; dueAt?: string; priority?: 'NORMAL' | 'HIGH' }

export const tasksApi = {
  list: (scope: 'mine' | 'all' | 'done', patientId?: string) => api<StaffTask[]>({ url: '/tasks', params: { scope, patientId } }),
  counts: () => api<{ mineOpen: number; unassignedOpen: number; overdue: number }>({ url: '/tasks/counts' }),
  create: (t: TaskInput) => api<StaffTask>({ method: 'POST', url: '/tasks', data: t }),
  update: (id: string, t: TaskInput) => api<StaffTask>({ method: 'PUT', url: `/tasks/${id}`, data: t }),
  done: (id: string, done: boolean, note?: string) => api<StaffTask>({ method: 'POST', url: `/tasks/${id}/done`, data: { done, note } }),
  cancel: (id: string) => api<StaffTask>({ method: 'POST', url: `/tasks/${id}/cancel` }),
};
