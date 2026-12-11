import { api } from '@/services/api';
import type { CashDay, CashDayClose, CashEntry, CashMethod, CashReceipt, CashType, ReportSummary } from '@/types/api';

export const INCOME_CATEGORIES = ['CONSULTATION', 'FOLLOW_UP', 'PROCEDURE', 'LAB', 'IMAGING', 'MEDICATION', 'PACKAGE', 'OTHER'] as const;
export const EXPENSE_CATEGORIES = ['RENT', 'SALARIES', 'SUPPLIES', 'UTILITIES', 'MAINTENANCE', 'MARKETING', 'TAXES', 'OTHER'] as const;
export const METHODS: CashMethod[] = ['CASH', 'CARD', 'WALLET', 'INSTAPAY', 'BANK_TRANSFER', 'OTHER'];

export interface EntryInput {
  type: CashType; amountMinor: number; method: CashMethod; category?: string; description?: string; appointmentId?: string; patientId?: string;
  redeemPoints?: number;
}

export const cashApi = {
  day: (date?: string) => api<CashDay>({ url: '/cash/day', params: { date } }),
  record: (e: EntryInput) => api<CashEntry>({ method: 'POST', url: '/cash/entries', data: e }),
  void: (id: string, reason: string) => api<CashEntry>({ method: 'POST', url: `/cash/entries/${id}/void`, data: { reason } }),
  receipt: (id: string) => api<CashReceipt>({ url: `/cash/entries/${id}/receipt` }),
  close: (date: string, countedCashMinor: number, note?: string) =>
    api<CashDayClose>({ method: 'POST', url: '/cash/close', data: { date, countedCashMinor, note } }),
  paidAppointments: (ids: string[]) =>
    api<Record<string, number>>({ url: '/cash/paid-appointments', params: { ids: ids.join(',') } }),
  report: (from: string, to: string) => api<ReportSummary>({ url: '/reports/summary', params: { from, to } }),
};
