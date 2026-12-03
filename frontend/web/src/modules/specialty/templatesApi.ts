import { api } from '@/services/api';
import type { LText, SpecialtyTemplate, TemplateSummary } from '@/types/api';

export const templatesApi = {
  available: () => api<TemplateSummary[]>({ url: '/specialty-templates' }),
  version: (owner: string, code: string, version: number) =>
    api<SpecialtyTemplate>({ url: `/specialty-templates/${owner}/${code}/versions/${version}` }),
  manageable: () => api<TemplateSummary[]>({ url: '/specialty-templates/manage' }),
  get: (id: string) => api<SpecialtyTemplate>({ url: `/specialty-templates/manage/${id}` }),
  create: (code: string, name: LText, cloneFromId?: string) =>
    api<SpecialtyTemplate>({ method: 'POST', url: '/specialty-templates/manage', data: { code, name, cloneFromId } }),
  update: (t: SpecialtyTemplate) => api<SpecialtyTemplate>({ method: 'PUT', url: `/specialty-templates/manage/${t.id}`, data: t }),
  publish: (id: string) => api<SpecialtyTemplate>({ method: 'POST', url: `/specialty-templates/manage/${id}/publish` }),
  newVersion: (id: string) => api<SpecialtyTemplate>({ method: 'POST', url: `/specialty-templates/manage/${id}/new-version` }),
  retire: (id: string) => api<void>({ method: 'POST', url: `/specialty-templates/manage/${id}/retire` }),
  discard: (id: string) => api<void>({ method: 'DELETE', url: `/specialty-templates/manage/${id}` }),
};

/** Text in the reader's language, falling back to the other language. */
export const lt = (t: LText | undefined, lang: string) => (lang === 'ar' ? t?.ar || t?.en : t?.en || t?.ar) ?? '';
