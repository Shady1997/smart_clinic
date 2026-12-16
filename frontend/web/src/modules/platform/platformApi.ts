import { useQuery } from '@tanstack/react-query';
import { api } from '@/services/api';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';

// ---- API keys and webhooks ----
export const SCOPES = ['patients.read', 'patients.write', 'appointments.read', 'fhir.read'] as const;
export type Scope = typeof SCOPES[number];
export interface ApiKey {
  id: string; name: string; prefix: string; scopes: Scope[]; allowedIps: string[]; perMinute: number; expiresAt?: string; revokedAt?: string;
  lastUsedAt?: string; lastUsedIp?: string; createdByName?: string; createdAt: string;
}
export interface WebhookEndpoint {
  id: string; name: string; url: string; events: string[]; active: boolean; consecutiveFailures: number; disabledReason?: string;
  lastDeliveryAt?: string; lastStatus?: number; createdAt: string;
}
export interface WebhookDelivery { id: string; event: string; status: 'PENDING' | 'DELIVERED' | 'FAILED'; attempts: number; responseCode?: number; error?: string; createdAt: string }

// ---- SSO ----
export interface SsoSettings {
  enabled: boolean; issuer?: string; clientId?: string; hasSecret: boolean; emailDomains: string[]; trustIdpMfa: boolean; requireSso: boolean;
  buttonLabel?: string; redirectUri: string;
}

// ---- Break-glass ----
export interface BreakGlassGrant {
  id: string; clinicId: string; userId: string; userName?: string; patientId: string; patientName?: string; reason: string; grantedAt: string;
  expiresAt: string; endedAt?: string; requests: number; reviewedAt?: string; reviewedByName?: string; appropriate?: boolean; reviewNote?: string;
}

// ---- Intelligence ----
export interface Risk {
  appointmentId: string; startAt: string; patientId?: string; patientName?: string; doctorName?: string; percent: number; level: 'LOW' | 'MEDIUM' | 'HIGH';
  factors: { code: 'PAST_NO_SHOWS' | 'FIRST_VISIT' | 'BOOKED_LONG_AGO' | 'RISKY_HOUR'; value?: string }[];
}
export interface Intelligence {
  days: number; appointments: number; noShowRate?: number; demand: number[][];
  utilisation: { doctorId: string; doctorName?: string; availableMinutes: number; bookedMinutes: number; seenMinutes: number; percent?: number; noShows: number }[];
  risks: Risk[]; retention: { month: string; newPatients: number; back30?: number; back90?: number; back180?: number }[];
  activePatients: number; lapsedChronic: { patientId: string; name?: string; condition: string; lastVisit: string }[];
}

// ---- Knowledge base ----
export interface Article {
  id: string; clinicId?: string; audience: 'STAFF' | 'PATIENTS'; title: string; body: string; tags: string[]; published: boolean; sortOrder: number;
  updatedByName?: string; updatedAt?: string;
}
export interface ArticleInput { title: string; body: string; tags: string[]; audience: 'STAFF' | 'PATIENTS'; allClinics: boolean; published: boolean; sortOrder?: number }

// ---- Support ----
export type TicketStatus = 'OPEN' | 'WAITING_FOR_CLINIC' | 'RESOLVED' | 'CLOSED';
export interface Ticket {
  id: string; number: string; organizationName?: string; subject: string; category: 'TECHNICAL' | 'BILLING' | 'ACCOUNT' | 'FEATURE_REQUEST' | 'OTHER';
  priority: 'NORMAL' | 'URGENT'; status: TicketStatus; createdByName?: string; lastActivityAt: string; unreadByClinic: boolean; unreadBySupport: boolean;
  messages: { authorName?: string; fromSupport: boolean; text: string; at: string }[];
}

// ---- Feature flags ----
export interface FeatureFlag { key: string; description?: string; enabled: boolean; rolloutPercent: number; enabledOrganizations: string[]; disabledOrganizations: string[] }

export const platformApi = {
  keys: () => api<ApiKey[]>({ url: '/integrations/api-keys' }),
  createKey: (b: { name: string; scopes: Scope[]; allowedIps?: string[]; expiresInDays?: number }) => api<{ key: ApiKey; secret: string }>({ method: 'POST', url: '/integrations/api-keys', data: b }),
  revokeKey: (id: string) => api<ApiKey>({ method: 'POST', url: `/integrations/api-keys/${id}/revoke` }),
  hooks: () => api<WebhookEndpoint[]>({ url: '/integrations/webhooks' }),
  hookEvents: () => api<string[]>({ url: '/integrations/webhooks/events' }),
  createHook: (b: { name: string; url: string; events: string[] }) => api<{ endpoint: WebhookEndpoint; secret: string }>({ method: 'POST', url: '/integrations/webhooks', data: b }),
  updateHook: (id: string, b: { name: string; url: string; events: string[]; active?: boolean }) => api<WebhookEndpoint>({ method: 'PUT', url: `/integrations/webhooks/${id}`, data: b }),
  deleteHook: (id: string) => api<void>({ method: 'DELETE', url: `/integrations/webhooks/${id}` }),
  testHook: (id: string) => api<void>({ method: 'POST', url: `/integrations/webhooks/${id}/test` }),
  deliveries: (id: string) => api<WebhookDelivery[]>({ url: `/integrations/webhooks/${id}/deliveries` }),

  sso: () => api<SsoSettings>({ url: '/organization/sso' }),
  saveSso: (b: Partial<Omit<SsoSettings, 'hasSecret' | 'redirectUri'>> & { clientSecret?: string }) => api<SsoSettings>({ method: 'PUT', url: '/organization/sso', data: b }),
  testSso: () => api<Record<string, string>>({ method: 'POST', url: '/organization/sso/test' }),
  ssoLookup: (email: string) => api<{ available: boolean; organizationName?: string; buttonLabel?: string }>({ url: '/auth/sso/lookup', params: { email } }),

  openGlass: (b: { medicalRecordNumber: string; reason: string; minutes: number }) => api<BreakGlassGrant>({ method: 'POST', url: '/break-glass', data: b }),
  myGlass: () => api<BreakGlassGrant[]>({ url: '/break-glass/mine' }),
  closeGlass: (id: string) => api<BreakGlassGrant>({ method: 'POST', url: `/break-glass/${id}/close` }),
  glassReview: (all = false) => api<BreakGlassGrant[]>({ url: '/break-glass', params: { all } }),
  reviewGlass: (id: string, appropriate: boolean, note?: string) => api<BreakGlassGrant>({ method: 'POST', url: `/break-glass/${id}/review`, data: { appropriate, note } }),

  intelligence: (days: number) => api<Intelligence>({ url: '/intelligence', params: { days } }),

  articles: (q?: string, audience?: string, drafts = false) => api<Article[]>({ url: '/knowledge', params: { q: q || undefined, audience: audience || undefined, drafts } }),
  saveArticle: (id: string | undefined, b: ArticleInput) => api<Article>({ method: id ? 'PUT' : 'POST', url: id ? `/knowledge/${id}` : '/knowledge', data: b }),
  deleteArticle: (id: string) => api<void>({ method: 'DELETE', url: `/knowledge/${id}` }),
  faq: (slug: string) => api<{ title: string; body: string }[]>({ url: `/public/sites/${slug}/faq` }),

  tickets: () => api<Ticket[]>({ url: '/support/tickets' }),
  ticket: (id: string) => api<Ticket>({ url: `/support/tickets/${id}` }),
  openTicket: (b: { subject: string; category: Ticket['category']; priority: Ticket['priority']; text: string }) => api<Ticket>({ method: 'POST', url: '/support/tickets', data: b }),
  replyTicket: (id: string, text: string, resolved = false) => api<Ticket>({ method: 'POST', url: `/support/tickets/${id}/reply`, data: { text, status: resolved ? 'RESOLVED' : undefined } }),
  adminTickets: (closed = false) => api<Ticket[]>({ url: '/admin/support/tickets', params: { closed } }),
  adminTicket: (id: string) => api<Ticket>({ url: `/admin/support/tickets/${id}` }),
  adminReply: (id: string, text: string, status: TicketStatus) => api<Ticket>({ method: 'POST', url: `/admin/support/tickets/${id}/reply`, data: { text: text || undefined, status } }),

  features: () => api<Record<string, boolean>>({ url: '/features' }),
  flags: () => api<FeatureFlag[]>({ url: '/admin/features' }),
  saveFlag: (b: Partial<FeatureFlag> & { key: string }) => api<FeatureFlag>({ method: 'PUT', url: '/admin/features', data: b }),

  dicomStatus: () => api<{ enabled: boolean }>({ url: '/dicom/status' }),
  openViewer: (documentId: string) => api<{ ohif: string; stone: string; studyUid: string }>({ method: 'POST', url: `/documents/${documentId}/viewer` }),
};

/** Feature switches for the current organization. Unknown or not yet loaded = on, so screens don't flicker. */
export function useFeature(key: string): boolean {
  const { organization } = useWorkspace();
  const q = useQuery({ queryKey: ['features', organization?.id], queryFn: platformApi.features, enabled: !!organization, staleTime: 60_000 });
  return q.data?.[key] ?? true;
}
