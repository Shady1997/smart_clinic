import { useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert, Button, Stack, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { AuthLayout } from '@/layouts/AuthLayout';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { api } from '@/services/api';
import { useAuth } from '@/modules/auth/AuthContext';
import type { InvitationPreview } from '@/types/api';

const KEY = 'sc.pendingInvite';

export function AcceptInvitationPage() {
  const { t, i18n } = useTranslation();
  const { status, user } = useAuth();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [params] = useSearchParams();
  // Keep the token out of the address bar; hold it for the sign-in round trip only.
  const [token] = useState(() => {
    const fromUrl = params.get('token');
    if (fromUrl) { sessionStorage.setItem(KEY, fromUrl); window.history.replaceState(null, '', '/invitations/accept'); }
    return fromUrl ?? sessionStorage.getItem(KEY) ?? '';
  });

  const preview = useQuery({
    queryKey: ['invitation-preview'],
    queryFn: () => api<InvitationPreview>({ method: 'POST', url: '/invitations/preview', data: { token } }),
    enabled: !!token, retry: false,
  });
  const accept = useMutation({
    mutationFn: () => api({ method: 'POST', url: '/invitations/accept', data: { token } }),
    onSuccess: async () => {
      sessionStorage.removeItem(KEY);
      await qc.invalidateQueries({ queryKey: ['workspaces'] });
      navigate('/', { replace: true });
    },
  });
  useEffect(() => () => { if (accept.isSuccess) sessionStorage.removeItem(KEY); }, [accept.isSuccess]);

  if (preview.isLoading || status === 'loading') return <AuthLayout title="…"><FullPageSpinner /></AuthLayout>;
  if (!preview.data) return <AuthLayout title={t('app.name')}><ErrorAlert error={preview.error ?? new Error()} /></AuthLayout>;

  const inv = preview.data;
  const roles = inv.roles.map((r) => t(`roles.${r}`, { defaultValue: r })).join(i18n.language === 'ar' ? '، ' : ', ');
  return (
    <AuthLayout title={t('invitation.title', { clinic: inv.clinicName })}>
      <Stack spacing={2.5}>
        <Typography>{t('invitation.body', { org: inv.organizationName, email: inv.email, clinic: inv.clinicName, roles })}</Typography>
        <ErrorAlert error={accept.error} />
        {status === 'authenticated' ? (
          <Button variant="contained" size="large" onClick={() => accept.mutate()} disabled={accept.isPending} loading={accept.isPending}>
            {t('invitation.accept')}
          </Button>
        ) : (
          <>
            <Alert severity="info">{t('invitation.signInFirst', { email: inv.email })}</Alert>
            <Stack direction="row" spacing={1.5}>
              <Button component={RouterLink} to="/login" state={{ from: '/invitations/accept' }} variant="contained">{t('auth.signIn')}</Button>
              <Button component={RouterLink} to="/register" state={{ from: '/invitations/accept' }}>{t('auth.createAccount')}</Button>
            </Stack>
          </>
        )}
        {user && user.email !== inv.email && <Alert severity="warning">{t('invitation.signInFirst', { email: inv.email })}</Alert>}
      </Stack>
    </AuthLayout>
  );
}
