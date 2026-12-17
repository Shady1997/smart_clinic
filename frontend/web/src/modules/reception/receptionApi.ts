import { api } from '@/services/api';

export interface QueueEntry {
  appointmentId: string; number: number; patientName?: string; doctorId: string; doctorName?: string; checkedInAt?: string;
  calledAt?: string; room?: string; estimatedMinutes: number; status: string;
}
export interface PublicEntry { number: number; doctorName?: string; room?: string; estimatedMinutes: number; calledAt?: string }
export interface Board { clinicName: string; nowServing: PublicEntry[]; waiting: PublicEntry[]; minutesPerPatient: number; at: string }
export interface DisplayInfo { token: string; tvPath: string; checkInPath: string }
export interface SelfCheckIn { number: number; doctorName?: string; time: string; estimatedMinutes: number; ahead: number }

export const receptionApi = {
  queue: () => api<QueueEntry[]>({ url: '/reception/queue' }),
  callNext: (doctorId?: string, room?: string) => api<QueueEntry>({ method: 'POST', url: '/reception/queue/call-next', data: { doctorId, room } }),
  call: (appointmentId: string, room?: string) => api<QueueEntry>({ method: 'POST', url: `/reception/queue/${appointmentId}/call`, data: { room } }),
  display: () => api<DisplayInfo>({ url: '/reception/display' }),
  replace: () => api<DisplayInfo>({ method: 'POST', url: '/reception/display/replace' }),
  board: (token: string) => api<Board>({ url: `/public/display/${token}/board` }),
  checkIn: (token: string, phone: string) => api<SelfCheckIn>({ method: 'POST', url: `/public/display/${token}/check-in`, data: { phone } }),
};
