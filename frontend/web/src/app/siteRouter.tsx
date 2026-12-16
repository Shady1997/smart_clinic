import { createBrowserRouter } from 'react-router-dom';
import { ClinicSiteHome } from '@/modules/website/HostSiteGate';
import { router } from './router';

/** On a clinic's own domain: "/" is the clinic's website; every other address is the normal app. */
export function siteRouter(slug: string) {
  return createBrowserRouter([
    { path: '/', element: <ClinicSiteHome slug={slug} /> },
    ...router.routes,
  ]);
}
