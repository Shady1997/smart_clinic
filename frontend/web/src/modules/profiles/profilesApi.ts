import { api } from '@/services/api';
import type {
  ClinicProfileContent, ClinicProfileView, DoctorProfileContent, DoctorProfileView, PrintHeader, PublicClinicPage, PublicDoctor, Slot,
} from '@/types/api';

const upload = (url: string, file: File) => {
  const data = new FormData();
  data.append('file', file);
  return { method: 'POST' as const, url, data, timeout: 60000 };
};

export const MAX_PHOTO_BYTES = 2 * 1024 * 1024;
export const PHOTO_TYPES = 'image/jpeg,image/png,image/webp';

export const profilesApi = {
  myDoctor: () => api<DoctorProfileView>({ url: '/profiles/doctor/me' }),
  saveDoctor: (draft: DoctorProfileContent) => api<DoctorProfileView>({ method: 'PUT', url: '/profiles/doctor/me', data: draft }),
  doctorPhoto: (file: File) => api<DoctorProfileView>(upload('/profiles/doctor/me/photo', file)),
  removeDoctorPhoto: () => api<DoctorProfileView>({ method: 'DELETE', url: '/profiles/doctor/me/photo' }),
  publishDoctor: () => api<DoctorProfileView>({ method: 'POST', url: '/profiles/doctor/me/publish' }),
  previewDoctor: (clinicId?: string) => api<PublicDoctor>({ url: '/profiles/doctor/me/preview', params: { clinicId } }),

  clinic: () => api<ClinicProfileView>({ url: '/profiles/clinic' }),
  saveClinic: (draft: ClinicProfileContent) => api<ClinicProfileView>({ method: 'PUT', url: '/profiles/clinic', data: draft }),
  slug: (slug: string) => api<ClinicProfileView>({ method: 'PUT', url: '/profiles/clinic/slug', data: { slug } }),
  clinicImage: (kind: 'logo' | 'cover', file: File) => api<ClinicProfileView>(upload(`/profiles/clinic/${kind}`, file)),
  removeClinicImage: (kind: 'logo' | 'cover') => api<ClinicProfileView>({ method: 'DELETE', url: `/profiles/clinic/${kind}` }),
  publishClinic: () => api<ClinicProfileView>({ method: 'POST', url: '/profiles/clinic/publish' }),
  previewClinic: () => api<PublicClinicPage>({ url: '/profiles/clinic/preview' }),
  printHeader: (clinicId: string, doctorId?: string) => api<PrintHeader>({ url: '/public/print-header', params: { clinicId, doctorId } }),

  publicClinic: (slug: string) => api<PublicClinicPage>({ url: `/public/clinics/${encodeURIComponent(slug)}` }),
  publicAvailability: (slug: string, doctorId: string, from: string, to: string) =>
    api<Slot[]>({ url: `/public/clinics/${encodeURIComponent(slug)}/doctors/${doctorId}/availability`, params: { from, to } }),
};

export const clinicPageUrl = (slug: string) => `${window.location.origin}/c/${slug}`;
