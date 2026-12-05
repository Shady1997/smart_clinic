import { RouterProvider } from 'react-router-dom';
import { AppProviders } from './AppProviders';
import { router } from './router';
import { WelcomeSplash } from '@/components/WelcomeSplash';

export default function App() {
  return (
    <AppProviders>
      <RouterProvider router={router} />
      <WelcomeSplash />
    </AppProviders>
  );
}
