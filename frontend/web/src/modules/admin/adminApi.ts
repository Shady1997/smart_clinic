import { api } from '@/services/api';
import type { AdminAiQuality, AdminJobs, AdminOrgDetail, AdminOrgRow, AdminOverview, AdminSystem, PageResult } from '@/types/api';

export const adminApi = {
  overview: () => api<AdminOverview>({ url: '/admin/overview' }),
  organizations: (q: string, status: string, page: number) =>
    api<PageResult<AdminOrgRow>>({ url: '/admin/organizations', params: { q: q || undefined, status: status || undefined, page } }),
  organization: (id: string) => api<AdminOrgDetail>({ url: `/admin/organizations/${id}` }),
  suspend: (id: string, reason: string, suspend: boolean) =>
    api<unknown>({ method: 'POST', url: `/admin/organizations/${id}/${suspend ? 'suspend' : 'reactivate'}`, data: { reason } }),
  extendTrial: (id: string, days: number, reason: string) => api<unknown>({ method: 'POST', url: `/admin/organizations/${id}/extend-trial`, data: { days, reason } }),
  grant: (id: string, planCode: string, until: string, reason: string) =>
    api<unknown>({ method: 'POST', url: `/admin/organizations/${id}/grant-plan`, data: { planCode, until, reason } }),
  ai: (days: number) => api<AdminAiQuality>({ url: '/admin/ai-quality', params: { days } }),
  jobs: () => api<AdminJobs>({ url: '/admin/jobs' }),
  retry: (id: string) => api<unknown>({ method: 'POST', url: `/admin/jobs/${id}/retry` }),
  dismiss: (id: string, reason: string) => api<unknown>({ method: 'POST', url: `/admin/jobs/${id}/dismiss`, data: { reason } }),
  system: () => api<AdminSystem>({ url: '/admin/system' }),
  importDrugs: (kind: 'medications' | 'interactions', form: FormData) =>
    api<{ imported: number; deactivated: number; errors: string[] }>({ method: 'POST', url: `/admin/${kind}/import`, data: form, timeout: 0 }),
};
