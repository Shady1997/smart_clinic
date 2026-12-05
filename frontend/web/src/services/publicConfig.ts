import { useQuery } from '@tanstack/react-query';
import { api } from './api';

export interface PublicConfig { captcha: { enabled: boolean; provider: string; siteKey?: string } }

/** Server settings the sign-in/sign-up pages need (e.g. the reCAPTCHA site key). Fails open: no captcha shown. */
export function usePublicConfig() {
  return useQuery({
    queryKey: ['public-config'],
    queryFn: () => api<PublicConfig>({ url: '/public/config' }),
    staleTime: 10 * 60_000,
    retry: 1,
  });
}
