import { api } from '@/services/api';

export interface WebsiteSettings {
  clinicId: string; primaryColor?: string; heroTitle?: string; seoTitle?: string; seoDescription?: string; showPrices: boolean;
  showReviews: boolean; showAssistant: boolean; customDomain?: string; domainToken?: string; domainVerified: boolean; domainVerifiedAt?: string;
}
export interface PublicService { code: string; name: string; nameAr?: string; category: string; priceMinor?: number }
export interface PublicReview { name?: string; rating: number; comment?: string; at: string; clinicReply?: string }
export interface PublicSite {
  slug: string; primaryColor?: string; heroTitle?: string; seoTitle?: string; seoDescription?: string; showAssistant: boolean; showPrices: boolean;
  services: PublicService[]; reviews?: { average: number; count: number; items: PublicReview[] }; currency?: string;
}
export interface AssistantReply { intent: string; text: string; action: 'NONE' | 'BOOK' | 'ASK_CALLBACK'; suggestions: string[] }

export const websiteApi = {
  get: () => api<WebsiteSettings>({ url: '/website' }),
  save: (s: Partial<WebsiteSettings>) => api<WebsiteSettings>({ method: 'PUT', url: '/website', data: s }),
  verify: () => api<WebsiteSettings>({ method: 'POST', url: '/website/verify-domain' }),
  site: (slug: string) => api<PublicSite>({ url: `/public/sites/${slug}` }),
  byHost: (host: string) => api<string | null>({ url: '/public/sites/by-host', params: { host } }),
  ask: (slug: string, message: string, name?: string, phone?: string) =>
    api<AssistantReply>({ method: 'POST', url: `/public/sites/${slug}/assistant`, data: { message, name, phone } }),
};
