import { api } from '@/services/api';
import type { BookingResult, DirectoryClinic, DirectoryClinicDetail, PageResult, Slot } from '@/types/api';

export interface DirectoryFilters { city?: string; area?: string; specialty?: string; q?: string; bookableOnly?: boolean; page?: number }

const clean = (f: DirectoryFilters) =>
  Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== '' && v !== false));

export const directoryApi = {
  search: (f: DirectoryFilters) => api<PageResult<DirectoryClinic>>({ url: '/directory/clinics', params: clean(f) }),
  cities: () => api<string[]>({ url: '/directory/cities' }),
  clinic: (id: string) => api<DirectoryClinicDetail>({ url: `/directory/clinics/${id}` }),
  availability: (clinicId: string, doctorId: string, from: string, to: string) =>
    api<Slot[]>({ url: `/directory/clinics/${clinicId}/doctors/${doctorId}/availability`, params: { from, to } }),
  book: (clinicId: string, doctorId: string, startAt: string, reason: string | undefined, consentToShareProfile: boolean,
    idempotencyKey: string, whatsappReminders = false, redeemPoints = 0) =>
    api<BookingResult>({
      method: 'POST', url: `/directory/clinics/${clinicId}/appointments`,
      data: { doctorId, startAt, reason, consentToShareProfile, whatsappReminders, redeemPoints }, headers: { 'Idempotency-Key': idempotencyKey },
    }),
};
