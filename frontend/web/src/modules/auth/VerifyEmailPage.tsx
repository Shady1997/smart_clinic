import { useEffect, useRef, useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import { Alert, Button, Stack } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { AuthLayout } from '@/layouts/AuthLayout';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { api } from '@/services/api';

export function VerifyEmailPage() {
  const { t } = useTranslation();
  const [params] = useSearchParams();
  const [state, setState] = useState<'working' | 'done' | 'error'>('working');
  const [error, setError] = useState<unknown>(null);
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return;
    started.current = true;
    const token = params.get('token') ?? '';
    // Remove the token from the address bar and history right away.
    window.history.replaceState(null, '', '/verify-email');
    api({ method: 'POST', url: '/auth/verify-email', data: { token } })
      .then(() => setState('done'))
      .catch((e) => { setError(e); setState('error'); });
  }, [params]);

  return (
    <AuthLayout title={t('auth.verifying')}>
      {state === 'working' && <FullPageSpinner />}
      {state !== 'working' && (
        <Stack spacing={2}>
          {state === 'done' ? <Alert severity="success">{t('auth.verified')}</Alert> : <ErrorAlert error={error} />}
          <Button component={RouterLink} to="/login" variant="contained">{t('auth.signIn')}</Button>
        </Stack>
      )}
    </AuthLayout>
  );
}
