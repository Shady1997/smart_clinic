import { api, http } from '@/services/api';
import { saveFile } from '@/services/saveFile';

export interface DataRequest {
  id: string; userId: string; userType: string; type: string; status: 'PENDING' | 'COMPLETED' | 'REJECTED' | 'CANCELLED'; reason?: string;
  createdAt: string; dueBy: string; processedAt?: string; adminNote?: string;
}

export const privacyApi = {
  downloadExport: async () => {
    const r = await http.get<Blob>('/me/data-export', { responseType: 'blob', timeout: 0 });
    await saveFile(r.data, `smart-clinic-my-data-${new Date().toISOString().slice(0, 10)}.json`);
  },
  requestDeletion: (reason?: string) => api<DataRequest>({ method: 'POST', url: '/me/deletion-request', data: { reason } }),
  cancelDeletion: () => api<DataRequest>({ method: 'POST', url: '/me/deletion-request/cancel' }),
  myRequests: () => api<DataRequest[]>({ url: '/me/data-requests' }),
  pending: () => api<DataRequest[]>({ url: '/admin/data-requests' }),
  complete: (id: string, note: string) => api<DataRequest>({ method: 'POST', url: `/admin/data-requests/${id}/complete`, data: { note } }),
  reject: (id: string, note: string) => api<DataRequest>({ method: 'POST', url: `/admin/data-requests/${id}/reject`, data: { note } }),
};
