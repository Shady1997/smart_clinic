import { useQuery } from '@tanstack/react-query';
import { api } from './api';

export interface PublicConfig { captcha: { enabled: boolean; provider: string; siteKey?: string }; hiddenPages?: string[] }

/** Pages that can never be hidden: the home page and Security (MFA set-up must stay reachable). */
const ALWAYS_SHOWN = new Set(['', 'security']);

const norm = (p: string) => p.trim().toLowerCase().replace(/^\/+|\/+$/g, '');

/**
 * Whether a page is hidden by HIDDEN_PAGES in .env. `menuPaths` are all the side-menu addresses: a sub-page
 * (e.g. /lab/orders/5) belongs to the longest menu address it starts with, and is hidden with it.
 */
export function isPageHidden(path: string, hidden: readonly string[] | undefined, menuPaths: readonly string[]): boolean {
  if (!hidden?.length) return false;
  const p = norm(path);
  const owner = menuPaths.map(norm)
    .filter((m) => p === m || (m !== '' && p.startsWith(`${m}/`)))
    .sort((a, b) => b.length - a.length)[0] ?? p;
  if (ALWAYS_SHOWN.has(owner)) return false;
  return hidden.map(norm).includes(owner);
}

/** Server settings the sign-in/sign-up pages need (e.g. the reCAPTCHA site key). Fails open: no captcha shown. */
export function usePublicConfig() {
  return useQuery({
    queryKey: ['public-config'],
    queryFn: () => api<PublicConfig>({ url: '/public/config' }),
    staleTime: 10 * 60_000,
    retry: 1,
  });
}
