import { api } from '@/services/api';
import type { BookingResult, PageResult, PaymentTransaction } from '@/types/api';

export const paymentsApi = {
  clinicList: (page = 0) => api<PageResult<PaymentTransaction>>({ url: '/payments', params: { page, size: 30 } }),
  refund: (id: string, amountMinor?: number, reason?: string) =>
    api<PaymentTransaction>({ method: 'POST', url: `/payments/${id}/refund`, data: { amountMinor, reason } }),
  mine: () => api<PaymentTransaction[]>({ url: '/me/payments' }),
  get: (id: string) => api<PaymentTransaction>({ url: `/me/payments/${id}` }),
  reconcile: (id: string) => api<PaymentTransaction>({ method: 'POST', url: `/me/payments/${id}/reconcile` }),
  sandboxComplete: (id: string, success: boolean) =>
    api<PaymentTransaction>({ method: 'POST', url: `/me/payments/${id}/sandbox-complete`, data: { success } }),
  resumeAppointment: (appointmentId: string) => api<BookingResult>({ method: 'POST', url: `/me/appointments/${appointmentId}/pay` }),
};

/** Sends the browser to the provider (or the in-app sandbox page). Only same-origin or https URLs are followed. */
export function goToCheckout(url: string) {
  const u = new URL(url, window.location.origin);
  if (u.origin === window.location.origin) window.location.assign(u.pathname + u.search);
  else if (u.protocol === 'https:') window.location.assign(u.toString());
  else throw new Error('Unsafe checkout URL');
}
