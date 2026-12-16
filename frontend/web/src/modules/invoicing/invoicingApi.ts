import { api } from '@/services/api';
import type { Appointment } from '@/types/api';

export interface ServicePrice { list: string; priceMinor: number }
export interface ServiceItem {
  id: string; code: string; name: string; nameAr?: string; category: string; priceMinor: number; taxRatePercent: number;
  durationMinutes?: number; etaItemCode?: string; active: boolean; prices: ServicePrice[];
}
export type ServiceInput = Omit<ServiceItem, 'id'>;

export type InvoiceStatus = 'DRAFT' | 'ISSUED' | 'PARTIALLY_PAID' | 'PAID' | 'VOID';
export type PayMethod = 'CASH' | 'CARD' | 'WALLET' | 'INSTAPAY' | 'BANK_TRANSFER' | 'OTHER';
export interface InvoiceLine {
  serviceId?: string; code?: string; description: string; category?: string; quantity: number; unitPriceMinor: number;
  discountMinor: number; taxRatePercent: number; taxMinor: number; totalMinor: number;
}
export interface Instalment { dueDate: string; amountMinor: number; paidMinor: number }
export interface InvoicePayment { cashEntryId: string; receiptNumber?: number; amountMinor: number; method: PayMethod; at: string; voided: boolean; voidReason?: string }
export interface EReceipt { status: 'QUEUED' | 'SUBMITTED' | 'VALID' | 'REJECTED' | 'FAILED'; uuid?: string; error?: string; submittedAt?: string }
export interface Invoice {
  id: string; clinicId: string; number?: string; patientId: string; patientName?: string; medicalRecordNumber?: string; appointmentId?: string;
  doctorName?: string; priceList?: string; currency: string; status: InvoiceStatus; lines: InvoiceLine[]; subtotalMinor: number;
  discountMinor: number; taxMinor: number; totalMinor: number; paidMinor: number; balanceMinor: number; note?: string; dueDate?: string;
  issuedAt?: string; createdAt: string; voidReason?: string; instalments: Instalment[]; payments: InvoicePayment[]; etaReceipt?: EReceipt;
}
export interface InvoiceList { invoices: Invoice[]; outstandingMinor: number; overdueMinor: number; overdueCount: number }
export interface Statement { patientId: string; currency?: string; totalMinor: number; paidMinor: number; balanceMinor: number; overdueMinor: number; invoices: Invoice[] }
export interface LineInput { serviceId?: string; description?: string; quantity?: number; unitPriceMinor?: number; discountMinor?: number; taxRatePercent?: number }
export interface InvoiceInput { patientId?: string; appointmentId?: string; priceList?: string; lines: LineInput[]; note?: string; dueDate?: string }
export interface BillingSettings {
  legalName?: string; taxRegistrationNumber?: string; branchCode?: string; activityCode?: string; paymentTermsDays: number; invoiceFooter?: string;
  etaEnabled: boolean; etaClientId?: string; etaSecretSet: boolean; etaPosSerial?: string; etaPosOsVersion?: string; etaAvailable: boolean; etaEnvironment?: string;
}
export type BillingSettingsInput = Partial<Omit<BillingSettings, 'etaSecretSet' | 'etaAvailable' | 'etaEnvironment'>> & { etaClientSecret?: string };

export const CATEGORIES = ['CONSULTATION', 'FOLLOW_UP', 'PROCEDURE', 'LAB', 'IMAGING', 'MEDICATION', 'PACKAGE', 'OTHER'] as const;

export const catalogApi = {
  list: () => api<ServiceItem[]>({ url: '/catalog/services' }),
  create: (s: ServiceInput) => api<ServiceItem>({ method: 'POST', url: '/catalog/services', data: s }),
  update: (id: string, s: ServiceInput) => api<ServiceItem>({ method: 'PUT', url: `/catalog/services/${id}`, data: s }),
};

export const invoiceApi = {
  list: (status?: InvoiceStatus, overdue = false, patientId?: string) =>
    api<InvoiceList>({ url: '/invoices', params: { status: status || undefined, overdue: overdue || undefined, patientId } }),
  get: (id: string) => api<Invoice>({ url: `/invoices/${id}` }),
  create: (i: InvoiceInput) => api<Invoice>({ method: 'POST', url: '/invoices', data: i }),
  update: (id: string, i: InvoiceInput) => api<Invoice>({ method: 'PUT', url: `/invoices/${id}`, data: i }),
  issue: (id: string) => api<Invoice>({ method: 'POST', url: `/invoices/${id}/issue` }),
  pay: (id: string, amountMinor: number, method: PayMethod) => api<Invoice>({ method: 'POST', url: `/invoices/${id}/payments`, data: { amountMinor, method } }),
  voidPayment: (id: string, cashEntryId: string, reason: string) =>
    api<Invoice>({ method: 'POST', url: `/invoices/${id}/payments/${cashEntryId}/void`, data: { reason } }),
  plan: (id: string, instalments: number, firstDueDate?: string) => api<Invoice>({ method: 'PUT', url: `/invoices/${id}/instalments`, data: { instalments, firstDueDate } }),
  void: (id: string, reason: string) => api<Invoice>({ method: 'POST', url: `/invoices/${id}/void`, data: { reason } }),
  statement: (patientId: string) => api<Statement>({ url: `/patients/${patientId}/statement` }),
  mine: () => api<Statement>({ url: '/me/invoices' }),
  settings: () => api<BillingSettings>({ url: '/billing-settings' }),
  saveSettings: (s: BillingSettingsInput) => api<BillingSettings>({ method: 'PUT', url: '/billing-settings', data: s }),
};

export type { Appointment };
