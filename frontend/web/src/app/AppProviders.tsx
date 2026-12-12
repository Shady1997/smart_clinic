import { useEffect, useMemo, type ReactNode } from 'react';
import { CacheProvider } from '@emotion/react';
import { CssBaseline, ThemeProvider } from '@mui/material';
import { ThemeModeProvider, useThemeMode } from '@/theme/ThemeMode';
import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { reportError } from '@/services/activity';
import { GlobalFeedback } from '@/components/GlobalFeedback';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { applyDocumentDirection } from '@/localization/i18n';
import { buildTheme } from '@/theme/theme';
import { ltrCache, rtlCache } from '@/theme/directionCache';
import { AuthProvider } from '@/modules/auth/AuthContext';
import { WorkspaceProvider } from '@/modules/organization/WorkspaceContext';
import { RealtimeProvider } from '@/modules/realtime/RealtimeProvider';

const queryClient = new QueryClient({
  // Any failed request that its screen doesn't show still gets a message (GlobalFeedback).
  queryCache: new QueryCache({ onError: (err, query) => { if (query.meta?.silent !== true) reportError(err); } }),
  mutationCache: new MutationCache({ onError: (err, _v, _c, mutation) => { if (mutation.meta?.silent !== true) reportError(err); } }),
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      // Never retry authorization or validation failures; they will not fix themselves.
      retry: (count, err) => !(err instanceof ApiError && err.status >= 400 && err.status < 500) && count < 2,
      refetchOnWindowFocus: false,
    },
  },
});

export function AppProviders({ children }: { children: ReactNode }) {
  return <ThemeModeProvider><ThemedProviders>{children}</ThemedProviders></ThemeModeProvider>;
}

function ThemedProviders({ children }: { children: ReactNode }) {
  const { i18n } = useTranslation();
  const { mode } = useThemeMode();
  const direction = i18n.language === 'ar' ? 'rtl' : 'ltr';
  useEffect(() => applyDocumentDirection(i18n.language), [i18n.language]);
  const theme = useMemo(() => buildTheme(direction, mode), [direction, mode]);

  return (
    <CacheProvider value={direction === 'rtl' ? rtlCache : ltrCache}>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <QueryClientProvider client={queryClient}>
          <GlobalFeedback />
          <AuthProvider>
            <RealtimeProvider>
              <WorkspaceProvider>{children}</WorkspaceProvider>
            </RealtimeProvider>
          </AuthProvider>
        </QueryClientProvider>
      </ThemeProvider>
    </CacheProvider>
  );
}
