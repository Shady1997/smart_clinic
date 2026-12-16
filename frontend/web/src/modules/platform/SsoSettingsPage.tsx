import { useEffect, useState } from 'react';
import { Alert, Button, Card, CardContent, FormControlLabel, Stack, Switch, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { platformApi } from './platformApi';

/** Organization single sign-on through its own identity provider (Keycloak, Microsoft Entra, Google Workspace…). */
export function SsoSettingsPage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { organization } = useWorkspace();
  const q = useQuery({ queryKey: ['sso', organization?.id], queryFn: platformApi.sso, enabled: !!organization });
  const [f, setF] = useState({ issuer: '', clientId: '', clientSecret: '', domains: '', buttonLabel: '', trustIdpMfa: false, enabled: false, requireSso: false });
  useEffect(() => {
    if (q.data) setF({ issuer: q.data.issuer ?? '', clientId: q.data.clientId ?? '', clientSecret: '', domains: q.data.emailDomains.join(', '), buttonLabel: q.data.buttonLabel ?? '',
      trustIdpMfa: q.data.trustIdpMfa, enabled: q.data.enabled, requireSso: q.data.requireSso });
  }, [q.data]);
  const save = useMutation({
    mutationFn: () => platformApi.saveSso({ issuer: f.issuer, clientId: f.clientId, clientSecret: f.clientSecret || undefined, emailDomains: f.domains.split(/[\s,]+/).filter(Boolean),
      buttonLabel: f.buttonLabel, trustIdpMfa: f.trustIdpMfa, enabled: f.enabled, requireSso: f.requireSso }),
    onSuccess: (d) => qc.setQueryData(['sso', organization?.id], d),
  });
  const test = useMutation({ mutationFn: platformApi.testSso });
  const set = (k: 'issuer' | 'clientId' | 'clientSecret' | 'domains' | 'buttonLabel') => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value });
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('sso.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('sso.intro')}</Typography>
      <ErrorAlert error={q.error ?? save.error ?? test.error} />
      {save.isSuccess && <Alert severity="success" sx={{ mb: 2 }}>{t('common.saved')}</Alert>}
      {test.isSuccess && <Alert severity="success" sx={{ mb: 2 }}>{t('sso.testOk')}</Alert>}
      <Card>
        <CardContent>
          <Stack spacing={2} sx={{ maxWidth: 640 }}>
            <Alert severity="info">{t('sso.redirect')} <bdi dir="ltr"><b>{q.data?.redirectUri}</b></bdi></Alert>
            <TextField label={t('sso.issuer')} placeholder="https://sso.myclinic.com/realms/clinic" value={f.issuer} onChange={set('issuer')} slotProps={{ htmlInput: { dir: 'ltr' } }} />
            <TextField label={t('sso.clientId')} value={f.clientId} onChange={set('clientId')} slotProps={{ htmlInput: { dir: 'ltr' } }} />
            <TextField label={t('sso.clientSecret')} type="password" value={f.clientSecret} onChange={set('clientSecret')}
              helperText={q.data?.hasSecret ? t('sso.secretKept') : undefined} autoComplete="new-password" />
            <TextField label={t('sso.domains')} placeholder="myclinic.com" value={f.domains} onChange={set('domains')} helperText={t('sso.domainsHelp')} slotProps={{ htmlInput: { dir: 'ltr' } }} />
            <TextField label={t('sso.buttonLabel')} value={f.buttonLabel} onChange={set('buttonLabel')} />
            <FormControlLabel control={<Switch checked={f.trustIdpMfa} onChange={(e) => setF({ ...f, trustIdpMfa: e.target.checked })} />} label={t('sso.trustMfa')} />
            <FormControlLabel control={<Switch checked={f.enabled} onChange={(e) => setF({ ...f, enabled: e.target.checked, requireSso: e.target.checked && f.requireSso })} />} label={t('sso.enabled')} />
            <FormControlLabel control={<Switch checked={f.requireSso} disabled={!f.enabled} onChange={(e) => setF({ ...f, requireSso: e.target.checked })} />} label={t('sso.required')} />
            {f.requireSso && <Alert severity="warning">{t('sso.requiredWarning')}</Alert>}
            <Stack direction="row" spacing={1.5}>
              <Button variant="outlined" loading={test.isPending} onClick={() => test.mutate()} disabled={!q.data?.issuer}>{t('sso.test')}</Button>
              <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
            </Stack>
          </Stack>
        </CardContent>
      </Card>
    </>
  );
}
