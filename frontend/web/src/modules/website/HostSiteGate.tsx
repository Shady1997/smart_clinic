import { useEffect, useState, type ReactNode } from 'react';
import { ClinicPublicPage } from '@/modules/profiles/ClinicPublicPage';
import { websiteApi } from './websiteApi';

const APP_HOSTS = /^(localhost|127\.|10\.|192\.168\.|.*\.ngrok-free\.(dev|app))/;

/**
 * Own domains (www.myclinic.com → the clinic's website). On the clinic's verified domain the site's home page is
 * the clinic page; everything else (sign-in, booking, the app) works as usual.
 */
export function HostSiteGate({ children, page }: { children: ReactNode; page: (slug: string) => ReactNode }) {
  const host = window.location.hostname;
  const check = window.location.pathname === '/' && !APP_HOSTS.test(host);
  const [slug, setSlug] = useState<string | null | undefined>(check ? undefined : null);
  useEffect(() => {
    if (!check) return;
    websiteApi.byHost(host).then((s) => setSlug(s ?? null)).catch(() => setSlug(null));
  }, [check, host]);
  if (slug === undefined) return null;
  return <>{slug ? page(slug) : children}</>;
}

export function ClinicSiteHome({ slug }: { slug: string }) { return <ClinicPublicPage slug={slug} />; }
