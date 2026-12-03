import { api } from '@/services/api';
import type { BillingOverview, Cycle, Invoice, Plan, Quote, Subscription, SubscriptionStatusView } from '@/types/api';

const base = (orgId: string) => `/organizations/${orgId}/subscription`;

export const billingApi = {
  plans: () => api<Plan[]>({ url: '/plans' }),
  status: (orgId: string) => api<SubscriptionStatusView>({ url: `${base(orgId)}/status` }),
  overview: (orgId: string) => api<BillingOverview>({ url: base(orgId) }),
  quote: (orgId: string, planCode: string, cycle: Cycle) => api<Quote>({ method: 'POST', url: `${base(orgId)}/quote`, data: { planCode, cycle } }),
  checkout: (orgId: string, planCode: string, cycle: Cycle, key: string) =>
    api<{ quote: Quote; invoiceId?: string; paymentId?: string; checkoutUrl?: string }>({
      method: 'POST', url: `${base(orgId)}/checkout`, data: { planCode, cycle }, headers: { 'Idempotency-Key': key } }),
  cancel: (orgId: string) => api<Subscription>({ method: 'POST', url: `${base(orgId)}/cancel` }),
  resume: (orgId: string) => api<Subscription>({ method: 'POST', url: `${base(orgId)}/resume` }),
  invoice: (orgId: string, id: string) => api<Invoice>({ url: `${base(orgId)}/invoices/${id}` }),
};

export const daysLeft = (iso?: string) => (iso ? Math.max(0, Math.ceil((new Date(iso).getTime() - Date.now()) / 86_400_000)) : 0);
