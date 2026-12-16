import { api } from '@/services/api';
import type { Appointment, BookingResult, DoctorSchedule, DoctorView, Slot } from '@/types/api';

export const appointmentsApi = {
  doctors: (clinicId: string) => api<DoctorView[]>({ url: `/clinics/${clinicId}/doctors` }),
  schedule: (clinicId: string, doctorId: string) => api<DoctorSchedule>({ url: `/clinics/${clinicId}/doctors/${doctorId}/schedule` }),
  saveSchedule: (clinicId: string, doctorId: string, s: DoctorSchedule) =>
    api<DoctorSchedule>({ method: 'PUT', url: `/clinics/${clinicId}/doctors/${doctorId}/schedule`, data: s }),
  availability: (clinicId: string, doctorId: string, from: string, to: string) =>
    api<Slot[]>({ url: `/clinics/${clinicId}/doctors/${doctorId}/availability`, params: { from, to } }),
  agenda: (from: string, to: string, doctorId?: string) =>
    api<Appointment[]>({ url: '/appointments', params: { from, to, doctorId: doctorId || undefined } }),
  forPatient: (patientId: string) => api<Appointment[]>({ url: `/patients/${patientId}/appointments` }),
  book: (patientId: string, doctorId: string, startAt: string, reason?: string) =>
    api<Appointment>({ method: 'POST', url: '/appointments', data: { patientId, doctorId, startAt, reason } }),
  reschedule: (id: string, startAt: string) => api<Appointment>({ method: 'POST', url: `/appointments/${id}/reschedule`, data: { startAt } }),
  cancel: (id: string, reason?: string) => api<Appointment>({ method: 'POST', url: `/appointments/${id}/cancel`, data: { reason } }),
  checkIn: (id: string) => api<Appointment>({ method: 'POST', url: `/appointments/${id}/check-in` }),
  noShow: (id: string) => api<Appointment>({ method: 'POST', url: `/appointments/${id}/no-show` }),
  startVisit: (id: string) => api<{ appointment: Appointment; visitId: string }>({ method: 'POST', url: `/appointments/${id}/start-visit` }),

  // Patient portal
  myDoctors: (clinicId: string) => api<DoctorView[]>({ url: `/me/clinics/${clinicId}/doctors` }),
  myAvailability: (clinicId: string, doctorId: string, from: string, to: string) =>
    api<Slot[]>({ url: `/me/clinics/${clinicId}/doctors/${doctorId}/availability`, params: { from, to } }),
  myAppointments: () => api<Appointment[]>({ url: '/me/appointments' }),
  myBook: (clinicId: string, doctorId: string, startAt: string, reason?: string, idempotencyKey?: string, redeemPoints = 0, forPatientId?: string) =>
    api<BookingResult>({ method: 'POST', url: '/me/appointments', data: { clinicId, doctorId, startAt, reason, redeemPoints, forPatientId },
      headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }),
  myCancel: (id: string) => api<Appointment>({ method: 'POST', url: `/me/appointments/${id}/cancel` }),
};

/** YYYY-MM-DD for "today" in a given IANA zone. */
export function todayIn(zone: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date());
}

export function addDays(isoDate: string, n: number): string {
  const d = new Date(`${isoDate}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

export function timeIn(iso: string, zone: string, lang: string): string {
  return new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { timeZone: zone, hour: '2-digit', minute: '2-digit' }).format(new Date(iso));
}

export function dateIn(iso: string, zone: string, lang: string): string {
  return new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { timeZone: zone, weekday: 'short', day: 'numeric', month: 'short' }).format(new Date(iso));
}

/** Calendar day (YYYY-MM-DD) of an instant in a zone, for grouping slots. */
export function dayKey(iso: string, zone: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(iso));
}
