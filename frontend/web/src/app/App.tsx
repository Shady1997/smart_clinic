import { RouterProvider } from 'react-router-dom';
import { AppProviders } from './AppProviders';
import { router } from './router';
import { WelcomeSplash } from '@/components/WelcomeSplash';
import { HostSiteGate } from '@/modules/website/HostSiteGate';
import { siteRouter } from './siteRouter';

export default function App() {
  return (
    <AppProviders>
      <HostSiteGate page={(slug) => <RouterProvider router={siteRouter(slug)} />}>
        <RouterProvider router={router} />
      </HostSiteGate>
      <WelcomeSplash />
    </AppProviders>
  );
}
