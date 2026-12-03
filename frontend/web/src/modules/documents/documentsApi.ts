import { api, http } from '@/services/api';
import type { DocumentExtraction, DocumentType, MedicalDocument } from '@/types/api';

export interface UploadInput {
  file: File; documentType: DocumentType; title?: string; description?: string; takenOn?: string; visitId?: string; orderId?: string;
}

export const MAX_UPLOAD_BYTES = 50 * 1024 * 1024;
export const ACCEPT = 'image/jpeg,image/png,image/webp,image/gif,image/heic,application/pdf,application/dicom,.dcm,video/mp4,video/quicktime,video/webm';

export const documentsApi = {
  list: (patientId: string, includeRemoved = false) =>
    api<MedicalDocument[]>({ url: `/patients/${patientId}/documents`, params: { includeRemoved } }),
  upload: (patientId: string, u: UploadInput, onProgress?: (pct: number) => void) => {
    const form = new FormData();
    form.append('file', u.file);
    form.append('documentType', u.documentType);
    for (const k of ['title', 'description', 'takenOn', 'visitId', 'orderId'] as const) {
      if (u[k]) form.append(k, u[k] as string);
    }
    return api<MedicalDocument>({
      method: 'POST', url: `/patients/${patientId}/documents`, data: form, timeout: 0,
      onUploadProgress: (e) => { if (e.total && onProgress) onProgress(Math.round((e.loaded / e.total) * 100)); },
    });
  },
  /** Fetches file bytes with the bearer token; returns an object URL the caller must revoke. */
  objectUrl: async (id: string) => {
    const r = await http.get<Blob>(`/documents/${id}/content`, { responseType: 'blob', timeout: 0 });
    return URL.createObjectURL(r.data);
  },
  download: async (doc: MedicalDocument) => {
    const r = await http.get<Blob>(`/documents/${doc.id}/content`, { params: { download: true }, responseType: 'blob', timeout: 0 });
    const url = URL.createObjectURL(r.data);
    const a = document.createElement('a');
    a.href = url;
    a.download = doc.originalFileName;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
  },
  extraction: (id: string) => api<DocumentExtraction | null>({ url: `/documents/${id}/extraction` }),
  retryExtraction: (id: string) => api<MedicalDocument>({ method: 'POST', url: `/documents/${id}/extraction/retry` }),
  markError: (id: string, reason: string) =>
    api<MedicalDocument>({ method: 'POST', url: `/documents/${id}/entered-in-error`, data: { reason } }),
};

export function formatBytes(n: number) {
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(0)} KB`;
  return `${(n / (1024 * 1024)).toFixed(1)} MB`;
}
