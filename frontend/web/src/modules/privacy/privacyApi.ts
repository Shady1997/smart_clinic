import { api, http } from '@/services/api';

export interface DataRequest {
  id: string; userId: string; userType: string; type: string; status: 'PENDING' | 'COMPLETED' | 'REJECTED'; reason?: string;
  createdAt: string; dueBy: string; processedAt?: string; adminNote?: string;
}

export const privacyApi = {
  downloadExport: async () => {
    const r = await http.get<Blob>('/me/data-export', { responseType: 'blob', timeout: 0 });
    const url = URL.createObjectURL(r.data);
    const a = document.createElement('a');
    a.href = url;
    a.download = `smart-clinic-my-data-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
  },
  requestDeletion: (reason?: string) => api<DataRequest>({ method: 'POST', url: '/me/deletion-request', data: { reason } }),
  myRequests: () => api<DataRequest[]>({ url: '/me/data-requests' }),
  pending: () => api<DataRequest[]>({ url: '/admin/data-requests' }),
  complete: (id: string, note: string) => api<DataRequest>({ method: 'POST', url: `/admin/data-requests/${id}/complete`, data: { note } }),
  reject: (id: string, note: string) => api<DataRequest>({ method: 'POST', url: `/admin/data-requests/${id}/reject`, data: { note } }),
};
